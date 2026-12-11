package org.cryptomator.common.cloud;

import org.apache.commons.lang3.SystemUtils;
import org.cryptomator.common.settings.VaultSettings;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.common.vaults.VaultConfigCache;
import org.cryptomator.cryptofs.VaultConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.mockito.Mockito.when;

// FAKE-TEST: real files, junctions and deny ACLs in a JUnit temp dir, pin states and availability from the in-memory FakeCloudFiles. No cloud storage client, no provider verification.
class OfflineStructureManagerTest {

	private static final List<String> STRUCTURE = List.of( //
			"vault.cryptomator", //
			"masterkey.cryptomator", //
			"d/AB/CDEFGH/dirid.c9r", //
			"d/AB/CDEFGH/sub.c9r/dir.c9r", //
			"d/AB/CDEFGH/long.c9s/name.c9s", //
			"d/AB/CDEFGH/link.c9r/symlink.c9r");
	private static final List<String> CONTENT = List.of( //
			"d/AB/CDEFGH/file.c9r", //
			"d/AB/CDEFGH/long.c9s/contents.c9r");

	@TempDir
	Path tmp;

	private Path vaultDir;
	private Path recordDir;
	private VaultSettings settings;
	private VaultConfig.UnverifiedVaultConfig config;
	private Vault vault;
	private ObservableList<Vault> vaultList;
	private final FakeCloudFiles cloud = new FakeCloudFiles();
	private final ExecutorService executor = Executors.newSingleThreadExecutor();
	private OfflineStructureManager manager;

	@BeforeEach
	void setup() throws IOException {
		vaultDir = Files.createDirectories(tmp.resolve("vault"));
		recordDir = tmp.resolve("settings").resolve("offline-structure");
		for (var path : STRUCTURE) {
			write(path);
		}
		for (var path : CONTENT) {
			write(path);
		}
		write("masterkey.cryptomator.bkup");
		settings = VaultSettings.withRandomId();
		settings.path.set(vaultDir);
		settings.keepStructureOffline.set(true);
		config = Mockito.mock(VaultConfig.UnverifiedVaultConfig.class);
		when(config.getKeyId()).thenReturn(URI.create("masterkeyfile:masterkey.cryptomator"));
		var configCache = Mockito.mock(VaultConfigCache.class);
		when(configCache.get()).thenReturn(config);
		vault = Mockito.mock(Vault.class);
		when(vault.getId()).thenReturn(settings.id);
		when(vault.getPath()).thenReturn(vaultDir);
		when(vault.getVaultSettings()).thenReturn(settings);
		when(vault.getVaultConfigCache()).thenReturn(configCache);
		vaultList = FXCollections.observableArrayList(vault);
		manager = new OfflineStructureManager(vaultList, cloud, cloud, executor, recordDir);
	}

	@AfterEach
	void tearDown() {
		executor.shutdownNow();
	}

	private void write(String relative) throws IOException {
		var file = vaultDir.resolve(relative);
		Files.createDirectories(file.getParent());
		Files.writeString(file, "x");
	}

	private Path file(String relative) {
		return vaultDir.resolve(relative);
	}

	private Set<Path> files(List<String> relative) {
		return relative.stream().map(this::file).collect(Collectors.toSet());
	}

	private Set<Path> calledFiles(PinState state) {
		return cloud.pinCalls().stream().filter(c -> c.state() == state).map(FakeCloudFiles.PinCall::file).collect(Collectors.toSet());
	}

	private Path recordFile() {
		return recordDir.resolve(settings.id + ".txt");
	}

	private SweepResult enable() {
		settings.keepStructureOffline.set(true);
		return manager.enable(vault).join();
	}

	private SweepResult disable() {
		settings.keepStructureOffline.set(false);
		return manager.disable(vault).join();
	}

	private static void junction(Path link, Path target) throws Exception {
		Assumptions.assumeTrue(SystemUtils.IS_OS_WINDOWS);
		Process p = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).redirectErrorStream(true).start();
		Assumptions.assumeTrue(p.waitFor() == 0, "mklink /J not available");
	}

	@Test
	void testUnsupportedClientMakesOptionUnavailableWithExplanationAndPinsNothing() {
		cloud.setPinningSupported(false);

		Assertions.assertTrue(manager.isPlatformSupported());
		Assertions.assertFalse(manager.supportsPinning(vault).join());
		Assertions.assertFalse(ResourceBundle.getBundle("i18n.strings", Locale.ROOT).getString("vaultOptions.general.keepStructureOffline.unsupported").isBlank());
		Assertions.assertEquals(SweepResult.NONE, enable());
		Assertions.assertEquals(List.of(), cloud.pinCalls());
		Assertions.assertFalse(Files.exists(recordFile()));
	}

	@Test
	void testUnsupportedPlatformHidesOptionAndPinsNothing() {
		cloud.setPlatformSupported(false);

		Assertions.assertFalse(manager.isPlatformSupported());
		Assertions.assertFalse(manager.supportsPinning(vault).join());
		Assertions.assertEquals(SweepResult.NONE, enable());
		Assertions.assertEquals(List.of(), cloud.pinCalls());
	}

	@Test
	void testEnablePinsCriticalAndStructureFilesButNeverContent() throws IOException {
		var result = enable();

		Assertions.assertEquals(new SweepResult(6, 6, 0, 0, 0), result);
		Assertions.assertEquals(files(STRUCTURE), calledFiles(PinState.PINNED));
		Assertions.assertEquals(6, cloud.pinCalls().size());
		for (var content : CONTENT) {
			Assertions.assertEquals(0, cloud.attributes(file(content)));
		}
		var recorded = Files.readAllLines(recordFile());
		Assertions.assertEquals(STRUCTURE.stream().map(p -> "pinned:" + p).collect(Collectors.toSet()), Set.copyOf(recorded), "ciphertext relative paths only");
	}

	@Test
	void testHubVaultMasterkeyIsNotPinned() {
		when(config.getKeyId()).thenReturn(URI.create("hub+https://hub.example.com/api/vaults/123"));

		var result = enable();

		Assertions.assertEquals(5, result.requested());
		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(file("masterkey.cryptomator")));
	}

	@Test
	void testOptionOffMakesZeroChanges() {
		settings.keepStructureOffline.set(false);

		Assertions.assertEquals(SweepResult.NONE, manager.sweep(vault).join());
		Assertions.assertEquals(SweepResult.NONE, manager.enable(vault).join());
		Assertions.assertEquals(List.of(), cloud.pinCalls());
		Assertions.assertFalse(Files.exists(recordDir));
	}

	@Test
	void testRerunMakesNoExtraChanges() throws IOException {
		enable();
		var callsAfterFirstRun = cloud.pinCalls().size();
		var recordAfterFirstRun = Files.readAllLines(recordFile());

		var result = manager.sweep(vault).join();

		Assertions.assertEquals(new SweepResult(0, 6, 0, 0, 0), result);
		Assertions.assertEquals(callsAfterFirstRun, cloud.pinCalls().size());
		Assertions.assertEquals(recordAfterFirstRun, Files.readAllLines(recordFile()));
	}

	@Test
	void testFailingPinWriteIsReportedAsFailure() {
		cloud.setFailOnSet(true);

		var result = enable();

		Assertions.assertEquals(new SweepResult(0, 0, 0, 0, 6), result);
	}

	@Test
	void testFailedPinFollowedByExternalPinIsNotRevertedOnDisable() {
		cloud.setFailOnSet(true);
		enable();
		cloud.setFailOnSet(false);
		// another program pins the files the app failed to pin
		for (var path : STRUCTURE) {
			cloud.setAttributes(file(path), FakeCloudFiles.PINNED);
		}

		var result = disable();

		Assertions.assertEquals(SweepResult.NONE, result);
		Assertions.assertEquals(Set.of(), calledFiles(PinState.DEFAULT));
		for (var path : STRUCTURE) {
			Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(file(path)));
		}
	}

	@Test
	void testPinByAnotherProgramDuringTheWriteIsNotClaimed() {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var reads = new AtomicInteger();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) {
				cloud.setAttributes(target, FakeCloudFiles.PINNED); // after the record write, before the pin write
			}
		});

		var enabled = enable();
		var disabled = disable();

		Assertions.assertEquals(new SweepResult(5, 6, 0, 0, 0), enabled);
		Assertions.assertEquals(new SweepResult(5, 0, 0, 0, 0), disabled);
		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(target));
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(target));
	}

	@Test
	void testPinByAnotherProgramAtTheNativeWriteIsNotClaimed() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		cloud.setOnPinStateWrite(f -> {
			if (f.equals(target)) {
				cloud.setAttributes(target, FakeCloudFiles.PINNED); // after the manager's final read, before the conditional write
			}
		});

		var enabled = enable();
		var recorded = Files.readAllLines(recordFile());
		cloud.setOnPinStateWrite(_ -> {});
		var disabled = disable();

		Assertions.assertEquals(new SweepResult(5, 6, 0, 0, 0), enabled);
		Assertions.assertFalse(recorded.contains("pinned:d/AB/CDEFGH/sub.c9r/dir.c9r"), "not the app's change");
		Assertions.assertEquals(new SweepResult(5, 0, 0, 0, 0), disabled);
		Assertions.assertTrue(cloud.pinCalls().stream().noneMatch(c -> c.file().equals(target) && c.applied()), "nothing written");
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(target));
	}

	@Test
	void testUnpinByAnotherProgramAtTheNativeWriteIsNotOverwritten() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		cloud.setOnPinStateWrite(f -> {
			if (f.equals(target)) {
				cloud.setAttributes(target, FakeCloudFiles.UNPINNED); // after the manager's final read, before the conditional write
			}
		});

		var enabled = enable();

		Assertions.assertEquals(new SweepResult(5, 5, 0, 1, 0), enabled);
		Assertions.assertTrue(cloud.pinCalls().stream().noneMatch(c -> c.file().equals(target) && c.applied()), "nothing written");
		Assertions.assertEquals(FakeCloudFiles.UNPINNED, cloud.attributes(target));
		Assertions.assertFalse(Files.readAllLines(recordFile()).contains("pinned:d/AB/CDEFGH/sub.c9r/dir.c9r"));
	}

	@Test
	void testUnpinByAnotherProgramAtTheNativeResetIsNotOverwritten() {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		enable();
		cloud.setOnPinStateWrite(f -> {
			if (f.equals(target)) {
				cloud.setAttributes(target, FakeCloudFiles.UNPINNED); // after the manager's final read, before the conditional reset
			}
		});

		var disabled = disable();

		Assertions.assertEquals(new SweepResult(5, 0, 0, 1, 0), disabled);
		Assertions.assertTrue(cloud.pinCalls().stream().noneMatch(c -> c.file().equals(target) && c.state() == PinState.DEFAULT && c.applied()), "nothing written");
		Assertions.assertEquals(FakeCloudFiles.UNPINNED, cloud.attributes(target));
		Assertions.assertFalse(Files.exists(recordFile()), "nothing owned any more");
	}

	@Test
	void testRecordWriteFailureIsReportedAndPinsNothing() throws IOException {
		Files.createDirectories(recordDir.getParent());
		Files.writeString(recordDir, "x"); // the record directory cannot be created

		var result = enable();

		Assertions.assertEquals(new SweepResult(0, 0, 0, 0, 6), result);
		Assertions.assertEquals(List.of(), cloud.pinCalls());
	}

	@Test
	void testRecordWriteFailureOnDisableResetsNothing() throws IOException {
		enable();
		Files.setAttribute(recordFile(), "dos:readonly", true);
		try {
			var failedRun = disable();

			Assertions.assertEquals(new SweepResult(0, 0, 0, 0, 6), failedRun);
			Assertions.assertEquals(Set.of(), calledFiles(PinState.DEFAULT));
		} finally {
			Files.setAttribute(recordFile(), "dos:readonly", false);
		}

		var retry = disable();

		Assertions.assertEquals(new SweepResult(6, 0, 0, 0, 0), retry);
		Assertions.assertFalse(Files.exists(recordFile()));
	}

	@Test
	void testUnreachableVaultFailsInsteadOfReportingSuccess() {
		enable();
		var calls = cloud.pinCalls().size();
		when(vault.getPath()).thenReturn(tmp.resolve("missing"));

		Assertions.assertThrows(CompletionException.class, this::enable);
		Assertions.assertThrows(CompletionException.class, this::disable);
		Assertions.assertEquals(calls, cloud.pinCalls().size());
		Assertions.assertTrue(Files.exists(recordFile()), "record kept");
	}

	@Test
	void testUnlistableVaultRootFailsInsteadOfReportingSuccess() throws Exception {
		try (var _ = denyListing(vaultDir)) {
			Assertions.assertThrows(CompletionException.class, this::enable);
		}
		Assertions.assertEquals(List.of(), cloud.pinCalls());
	}

	@Test
	void testUnlistableDirectoryIsReportedAsFailed() throws Exception {
		var hidden = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		SweepResult result;
		try (var _ = denyListing(hidden.getParent())) {
			result = enable();
		}

		Assertions.assertEquals(new SweepResult(5, 5, 0, 0, 1), result);
		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(hidden));
	}

	@Test
	void testPinRequestIsNotSuccessUntilTheFileIsLocal() {
		var dirFile = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var nameFile = file("d/AB/CDEFGH/long.c9s/name.c9s");
		cloud.setAttributes(dirFile, FakeCloudFiles.OFFLINE | FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		cloud.setAttributes(nameFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS); // pinned later, but not fully downloaded

		var first = enable();

		Assertions.assertEquals(new SweepResult(6, 4, 2, 0, 0), first);

		cloud.setAttributes(dirFile, FakeCloudFiles.PINNED); // downloaded by the client
		var second = manager.sweep(vault).join();

		Assertions.assertEquals(new SweepResult(0, 5, 1, 0, 0), second);
	}

	@Test
	void testDisableRevertsOnlyVerifiedOwnChanges() {
		var userPinned = file("masterkey.cryptomator");
		var userUnpinned = file("d/AB/CDEFGH/long.c9s/name.c9s");
		cloud.setAttributes(userPinned, FakeCloudFiles.PINNED);
		cloud.setAttributes(userUnpinned, FakeCloudFiles.UNPINNED);

		var enabled = enable();
		var disabled = disable();

		Assertions.assertEquals(new SweepResult(4, 5, 0, 1, 0), enabled);
		Assertions.assertEquals(new SweepResult(4, 0, 0, 0, 0), disabled);
		var ownChanges = calledFiles(PinState.PINNED);
		Assertions.assertEquals(ownChanges, calledFiles(PinState.DEFAULT));
		Assertions.assertFalse(ownChanges.contains(userPinned));
		Assertions.assertFalse(ownChanges.contains(userUnpinned));
		Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(userPinned));
		Assertions.assertEquals(FakeCloudFiles.UNPINNED, cloud.attributes(userUnpinned));
		Assertions.assertFalse(Files.exists(recordFile()));
	}

	@Test
	void testConcurrentClientChangeIsNotReverted() {
		var unpinnedByClient = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var resetByClient = file("d/AB/CDEFGH/dirid.c9r");
		enable();
		// another process changes recorded files after the app pinned them
		cloud.setAttributes(unpinnedByClient, FakeCloudFiles.UNPINNED);
		cloud.setAttributes(resetByClient, 0);

		var result = disable();

		Assertions.assertEquals(new SweepResult(4, 0, 0, 2, 0), result);
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(unpinnedByClient));
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(resetByClient));
		Assertions.assertEquals(FakeCloudFiles.UNPINNED, cloud.attributes(unpinnedByClient));
	}

	@Test
	void testDisableWhileEnabledAndCorruptRecordChangeNothing() throws IOException {
		enable();
		var calls = cloud.pinCalls().size();
		Assertions.assertEquals(SweepResult.NONE, manager.disable(vault).join(), "option still enabled");

		Files.writeString(recordFile(), "../outside.c9r\n");
		Assertions.assertEquals(SweepResult.NONE, disable(), "corrupt record is treated as empty");
		Assertions.assertEquals(calls, cloud.pinCalls().size());
	}

	@Test
	void testVaultNotInListIsRejected() {
		vaultList.clear();

		Assertions.assertEquals(SweepResult.NONE, enable());
		Assertions.assertEquals(List.of(), cloud.pinCalls());
	}

	@Test
	void testJunctionToOutsideNamedLikeStructureFileIsNotPinned() throws Exception {
		var outside = Files.createDirectories(tmp.resolve("outside"));
		Files.writeString(outside.resolve("dir.c9r"), "x");
		Files.createDirectories(file("d/AB/CDEFGH/evil.c9r"));
		junction(file("d/AB/CDEFGH/evil.c9r/dir.c9r"), outside);

		var result = enable();

		Assertions.assertEquals(6, result.requested());
		Assertions.assertEquals(files(STRUCTURE), calledFiles(PinState.PINNED));
	}

	@Test
	void testFileReplacedByJunctionBeforeTheWriteIsSkipped() throws Exception {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var outside = Files.createDirectories(tmp.resolve("outside"));
		var prepared = tmp.resolve("prepared");
		junction(prepared, outside);
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && Files.exists(prepared)) {
				try {
					Files.delete(target);
					Files.move(prepared, target);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}
		});

		var result = enable();

		Assertions.assertEquals(new SweepResult(5, 5, 0, 1, 0), result);
		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(target));
	}

	@Test
	void testFileReplacedByJunctionAfterTheRecordIsWrittenIsNotPinned() throws Exception {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var outside = Files.createDirectories(tmp.resolve("outside"));
		var prepared = tmp.resolve("prepared");
		junction(prepared, outside);
		var reads = new AtomicInteger();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) { // the record entry is durable now
				replace(target, prepared);
			}
		});

		var result = enable();

		Assertions.assertEquals(new SweepResult(5, 5, 0, 1, 0), result);
		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(target));
		Assertions.assertFalse(Files.readAllLines(recordFile()).contains("pinned:d/AB/CDEFGH/sub.c9r/dir.c9r"));
	}

	@Test
	void testFileReplacedByJunctionAfterTheReleaseIsWrittenIsNotReset() throws Exception {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var outside = Files.createDirectories(tmp.resolve("outside"));
		var prepared = tmp.resolve("prepared");
		junction(prepared, outside);
		enable();
		var reads = new AtomicInteger();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) { // the release is durable now
				replace(target, prepared);
			}
		});

		var result = disable();

		Assertions.assertEquals(new SweepResult(5, 0, 0, 1, 0), result);
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		Assertions.assertFalse(Files.exists(recordFile()), "nothing owned any more");
	}

	@Test
	void testLostPinOfAFileReplacedByAJunctionIsNotResetLater() throws Exception {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var outside = Files.createDirectories(tmp.resolve("outside"));
		var prepared = tmp.resolve("prepared");
		junction(prepared, outside);
		enable();
		// another program removes the app's pin and replaces the file with a junction to outside the vault
		cloud.setAttributes(target, 0);
		replace(target, prepared);

		var sweep = manager.sweep(vault).join();

		// the program restores the file and pins it
		Files.move(target, tmp.resolve("moved"));
		write("d/AB/CDEFGH/sub.c9r/dir.c9r");
		cloud.setAttributes(target, FakeCloudFiles.PINNED);
		var disabled = disable();

		Assertions.assertEquals(new SweepResult(0, 5, 0, 0, 0), sweep, "the junction is not planned");
		Assertions.assertEquals(new SweepResult(5, 0, 0, 0, 0), disabled);
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(target));
	}

	@Test
	void testRemovedFileIsNotResetWhenAnotherProgramCreatesAndPinsItLater() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		enable();
		Files.delete(target); // removed by the user

		manager.sweep(vault).join();
		write("d/AB/CDEFGH/sub.c9r/dir.c9r"); // created and pinned by another program
		cloud.setAttributes(target, FakeCloudFiles.PINNED);
		var disabled = disable();

		Assertions.assertEquals(new SweepResult(5, 0, 0, 0, 0), disabled);
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
	}

	@ParameterizedTest
	@ValueSource(ints = {0, FakeCloudFiles.UNPINNED})
	void testLostPinThatCannotBeRecordedIsNotResetLater(int changedTo) throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		enable();
		cloud.setAttributes(target, changedTo); // another program removes the app's pin
		SweepResult sweep;
		Files.setAttribute(recordFile(), "dos:readonly", true);
		try {
			sweep = manager.sweep(vault).join();
		} finally {
			Files.setAttribute(recordFile(), "dos:readonly", false);
		}
		cloud.setAttributes(target, FakeCloudFiles.PINNED); // and pins it again

		var disabled = disable();

		Assertions.assertEquals(new SweepResult(0, 5, 0, 0, 1), sweep);
		Assertions.assertEquals(new SweepResult(5, 0, 0, 0, 0), disabled);
		Assertions.assertEquals(1, cloud.pinCalls().stream().filter(c -> c.file().equals(target) && c.state() == PinState.PINNED).count(), "no new pin attempt");
		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(target));
		Assertions.assertFalse(Files.exists(recordFile()));
	}

	@Test
	void testDisableDuringTheFinalStateReadPinsNothingMore() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var reads = new AtomicInteger();
		var queuedDisable = new AtomicReference<CompletableFuture<SweepResult>>();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) { // the final read before the pin write
				settings.keepStructureOffline.set(false); // as the options dialog does
				queuedDisable.set(manager.disable(vault));
			}
		});

		enable();
		queuedDisable.get().join();

		Assertions.assertFalse(calledFiles(PinState.PINNED).contains(target));
		Assertions.assertEquals(calledFiles(PinState.PINNED), calledFiles(PinState.DEFAULT), "pins before the change are reset");
		for (var path : STRUCTURE) {
			Assertions.assertEquals(0, cloud.attributes(file(path)));
		}
		Assertions.assertFalse(Files.exists(recordFile()));
	}

	@Test
	void testReEnableDuringTheFinalStateReadResetsNothingMore() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		enable();
		var reads = new AtomicInteger();
		var queuedEnable = new AtomicReference<CompletableFuture<SweepResult>>();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) { // the final read before the reset
				settings.keepStructureOffline.set(true); // as the options dialog does
				queuedEnable.set(manager.enable(vault));
			}
		});

		disable();
		queuedEnable.get().join();

		Assertions.assertFalse(calledFiles(PinState.DEFAULT).contains(target));
		for (var path : STRUCTURE) {
			Assertions.assertEquals(FakeCloudFiles.PINNED, cloud.attributes(file(path)));
		}
		Assertions.assertEquals(STRUCTURE.stream().map(p -> "pinned:" + p).collect(Collectors.toSet()), Set.copyOf(Files.readAllLines(recordFile())), "the pin is still the app's change");
	}

	@Test
	void testStaleRunWritesNothingAfterTheOptionChanged() throws Exception {
		var started = new CountDownLatch(1);
		var proceed = new CountDownLatch(1);
		executor.execute(() -> { // keeps the executor busy until the option was changed twice
			started.countDown();
			try {
				proceed.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		started.await();
		var staleEnable = manager.enable(vault);
		settings.keepStructureOffline.set(false);
		var staleDisable = manager.disable(vault);
		settings.keepStructureOffline.set(true);
		var currentEnable = manager.enable(vault);
		proceed.countDown();

		Assertions.assertEquals(SweepResult.NONE, staleEnable.join());
		Assertions.assertEquals(SweepResult.NONE, staleDisable.join());
		Assertions.assertEquals(new SweepResult(6, 6, 0, 0, 0), currentEnable.join());
		Assertions.assertEquals(6, cloud.pinCalls().size());
	}

	@Test
	void testPinThatCannotBeRecordedIsUndone() throws IOException {
		var target = file("d/AB/CDEFGH/sub.c9r/dir.c9r");
		var reads = new AtomicInteger();
		cloud.setOnPinStateRead(f -> {
			if (f.equals(target) && reads.incrementAndGet() == 2) { // after the intent was recorded, before the pin write
				setReadOnly(recordFile(), true);
			}
		});
		SweepResult result;
		try {
			result = enable();
		} finally {
			setReadOnly(recordFile(), false);
		}

		Assertions.assertTrue(calledFiles(PinState.PINNED).contains(target));
		Assertions.assertTrue(calledFiles(PinState.DEFAULT).contains(target), "undone");
		Assertions.assertEquals(0, cloud.attributes(target));
		Assertions.assertTrue(result.failed() > 0);
		Assertions.assertFalse(Files.readAllLines(recordFile()).contains("pinned:d/AB/CDEFGH/sub.c9r/dir.c9r"));
	}

	private static void setReadOnly(Path file, boolean readOnly) {
		try {
			Files.setAttribute(file, "dos:readonly", readOnly);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void replace(Path file, Path replacement) {
		try {
			Files.delete(file);
			Files.move(replacement, file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// denies listing the directory to the current user; the returned handle restores the original ACL
	private static AutoCloseable denyListing(Path dir) throws Exception {
		Assumptions.assumeTrue(SystemUtils.IS_OS_WINDOWS);
		var view = Files.getFileAttributeView(dir, AclFileAttributeView.class);
		Assumptions.assumeTrue(view != null, "no ACL support");
		var original = view.getAcl();
		var user = dir.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(System.getProperty("user.name"));
		var acl = new ArrayList<AclEntry>();
		acl.add(AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(user).setPermissions(AclEntryPermission.LIST_DIRECTORY).build());
		acl.addAll(original);
		view.setAcl(acl);
		AutoCloseable restore = () -> view.setAcl(original);
		try (var _ = Files.list(dir)) {
			restore.close();
			Assumptions.abort("listing is not denied");
		} catch (AccessDeniedException e) {
			// expected
		}
		return restore;
	}
}
