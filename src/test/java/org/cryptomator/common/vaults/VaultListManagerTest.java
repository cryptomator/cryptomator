package org.cryptomator.common.vaults;

import org.cryptomator.common.Environment;
import org.cryptomator.common.cloud.FakeCloudFiles;
import org.cryptomator.common.cloud.PlaceholderDetector;
import org.cryptomator.common.settings.Settings;
import org.cryptomator.common.settings.SettingsProvider;
import org.cryptomator.common.settings.VaultSettings;
import org.cryptomator.cryptofs.VaultConfig;
import org.cryptomator.cryptolib.api.CryptorProvider;
import org.cryptomator.cryptolib.api.Masterkey;
import org.cryptomator.ui.keyloading.masterkeyfile.MasterkeyFileLoadingStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import java.io.IOException;
import java.io.StringReader;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.List;
import java.util.PropertyResourceBundle;

import static org.cryptomator.common.Constants.MASTERKEY_FILENAME;
import static org.cryptomator.common.Constants.VAULTCONFIG_FILENAME;
import static org.cryptomator.cryptofs.common.Constants.DATA_DIR_NAME;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VaultListManagerTest {

	@Test
	void testAssertIsVaultDirectoryWhenDataDirIsMissing(@TempDir Path tmpDir) {
		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.MISSING_DATA_DIR, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryWhenDataDirIsFile(@TempDir Path tmpDir) throws IOException {
		Files.createFile(tmpDir.resolve(DATA_DIR_NAME));

		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.DATA_NOT_A_DIRECTORY, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryWhenVaultConfigAndMasterkeyAreMissing(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));

		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.MISSING_VAULT_CONFIG, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryAcceptsModernVault(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));
		Files.createFile(tmpDir.resolve(VAULTCONFIG_FILENAME));

		assertDoesNotThrow(() -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});
	}

	@Test
	void testAssertIsVaultDirectoryAcceptsLegacyVaultCandidate(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));
		Files.createFile(tmpDir.resolve(MASTERKEY_FILENAME));

		assertDoesNotThrow(() -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});
	}

	@Test
	void testRedetermineVaultStateUpdatesState(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(tmpDir.resolve("missing"));

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.MISSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateKeepsUnchangedState(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.MISSING);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(tmpDir.resolve("missing"));

		try (var _ = Mockito.mockStatic(Platform.class)) {
			assertEquals(VaultState.Value.MISSING, VaultListManager.redetermineVaultState(vault));
		}

		assertEquals(VaultState.Value.MISSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateKeepsStateAdmittedMeanwhile(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenAnswer(_ -> {
			state.transition(VaultState.Value.LOCKED, VaultState.Value.PROCESSING); // an unlock is admitted during the check
			return tmpDir.resolve("missing");
		});

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.PROCESSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateMarksError(@TempDir Path tmpDir) throws IOException {
		var notADirectory = Files.createFile(tmpDir.resolve("file"));
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(notADirectory);

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.ERROR, state.getValue());
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testStartupKeepsVaultLockedIfOnlineOnlyConfigCannotBeRead(@TempDir Path tmpDir) throws IOException {
		var cloud = new FakeCloudFiles();
		cloud.setAttributes(tmpDir.resolve(VAULTCONFIG_FILENAME), FakeCloudFiles.OFFLINE);
		try (var _ = vaultWithLockedConfig(tmpDir)) {
			var created = createAtStartup(tmpDir, cloud);

			assertEquals(VaultState.Value.LOCKED, created.state());
			assertInstanceOf(FileSystemException.class, created.initialError());
		}
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testStartupMarksErrorIfLocalConfigCannotBeRead(@TempDir Path tmpDir) throws IOException {
		try (var _ = vaultWithLockedConfig(tmpDir)) {
			var created = createAtStartup(tmpDir, new FakeCloudFiles());

			assertEquals(VaultState.Value.ERROR, created.state());
			assertInstanceOf(FileSystemException.class, created.initialError());
		}
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testRedetermineVaultStateKeepsLockedIfOnlineOnlyConfigCannotBeRead(@TempDir Path tmpDir) throws IOException {
		var cloud = new FakeCloudFiles();
		cloud.setAttributes(tmpDir.resolve(VAULTCONFIG_FILENAME), FakeCloudFiles.OFFLINE);
		try (var _ = vaultWithLockedConfig(tmpDir)) {
			var vault = vaultAt(tmpDir, VaultState.Value.LOCKED, vaultSettings(tmpDir));
			try (var _ = Mockito.mockStatic(Platform.class)) {
				assertEquals(VaultState.Value.LOCKED, VaultListManager.redetermineVaultState(vault, cloud));
			}
			Mockito.verify(vault).setLastKnownException(Mockito.any(FileSystemException.class));
		}
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testRedetermineVaultStateMarksErrorIfLocalConfigCannotBeRead(@TempDir Path tmpDir) throws IOException {
		try (var _ = vaultWithLockedConfig(tmpDir)) {
			var vault = vaultAt(tmpDir, VaultState.Value.LOCKED, vaultSettings(tmpDir));
			try (var _ = Mockito.mockStatic(Platform.class)) {
				assertEquals(VaultState.Value.ERROR, VaultListManager.redetermineVaultState(vault, new FakeCloudFiles()));
			}
			Mockito.verify(vault).setLastKnownException(Mockito.any(FileSystemException.class));
		}
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testRedetermineVaultStateSetsKeyLoaderOnceOnlineOnlyConfigBecomesReadable(@TempDir Path tmpDir) throws Exception {
		var cloud = new FakeCloudFiles();
		var config = tmpDir.resolve(VAULTCONFIG_FILENAME);
		cloud.setAttributes(config, FakeCloudFiles.OFFLINE);
		var settings = vaultSettings(tmpDir);
		var vault = vaultAt(tmpDir, VaultState.Value.LOCKED, settings);
		try (var _ = vaultWithLockedConfig(tmpDir); var _ = Mockito.mockStatic(Platform.class)) {
			assertEquals(VaultState.Value.LOCKED, VaultListManager.redetermineVaultState(vault, cloud));
			assertNull(settings.lastKnownKeyLoader.get());
		}

		Files.writeString(config, validConfigToken());
		try (var _ = Mockito.mockStatic(Platform.class)) {
			assertEquals(VaultState.Value.LOCKED, VaultListManager.redetermineVaultState(vault, cloud));
		}

		assertEquals(MasterkeyFileLoadingStrategy.SCHEME, settings.lastKnownKeyLoader.get());
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	void testRedetermineVaultStateKeepsKnownKeyLoader(@TempDir Path tmpDir) throws Exception {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));
		Files.writeString(tmpDir.resolve(VAULTCONFIG_FILENAME), validConfigToken());
		var settings = vaultSettings(tmpDir);
		settings.lastKnownKeyLoader.set("hub+https");
		var vault = vaultAt(tmpDir, VaultState.Value.LOCKED, settings);

		try (var _ = Mockito.mockStatic(Platform.class)) {
			assertEquals(VaultState.Value.LOCKED, VaultListManager.redetermineVaultState(vault));
		}

		assertEquals("hub+https", settings.lastKnownKeyLoader.get());
	}

	private record Created(VaultState.Value state, Exception initialError) {}

	private Created createAtStartup(Path vaultDir, PlaceholderDetector detector) throws IOException {
		var settings = Settings.create(Mockito.mock(SettingsProvider.class), Mockito.mock(Environment.class));
		settings.directories.add(vaultSettings(vaultDir));
		var component = Mockito.mock(VaultComponent.class);
		Mockito.when(component.vault()).thenReturn(Mockito.mock(Vault.class));
		var factory = Mockito.mock(VaultComponent.Factory.class);
		Mockito.when(factory.create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(component);
		var bundle = new PropertyResourceBundle(new StringReader("defaults.vault.vaultName=Vault"));

		new VaultListManager(FXCollections.observableArrayList(), Mockito.mock(AutoLocker.class), List.of(), factory, bundle, settings, detector);

		var state = ArgumentCaptor.forClass(VaultState.Value.class);
		var error = ArgumentCaptor.forClass(Exception.class);
		Mockito.verify(factory).create(Mockito.any(), Mockito.any(), state.capture(), error.capture());
		return new Created(state.getValue(), error.getValue());
	}

	/**
	 * Creates a vault directory with a vault config that exists, but fails to be read: the config is under an exclusive byte-range lock, which Windows enforces for other handles.
	 * Closing the result releases the lock.
	 */
	private FileChannel vaultWithLockedConfig(Path vaultDir) throws IOException {
		Files.createDirectory(vaultDir.resolve(DATA_DIR_NAME));
		var config = vaultDir.resolve(VAULTCONFIG_FILENAME);
		Files.writeString(config, "content");
		var channel = FileChannel.open(config, StandardOpenOption.READ, StandardOpenOption.WRITE);
		channel.lock(0, Long.MAX_VALUE, false);
		return channel;
	}

	private static VaultSettings vaultSettings(Path vaultDir) {
		var vaultSettings = VaultSettings.withRandomId();
		vaultSettings.path.set(vaultDir);
		return vaultSettings;
	}

	private Vault vaultAt(Path vaultDir, VaultState.Value state, VaultSettings settings) {
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(new VaultState(state));
		Mockito.when(vault.getPath()).thenReturn(vaultDir);
		Mockito.when(vault.getVaultSettings()).thenReturn(settings);
		Mockito.when(vault.getVaultConfigCache()).thenReturn(new VaultConfigCache(settings));
		return vault;
	}

	private String validConfigToken() throws Exception {
		var key = Masterkey.generate(SecureRandom.getInstanceStrong());
		var config = VaultConfig.createNew().cipherCombo(CryptorProvider.Scheme.SIV_GCM).shorteningThreshold(220).build();
		return config.toToken(MasterkeyFileLoadingStrategy.SCHEME + ":" + MASTERKEY_FILENAME, key.getEncoded());
	}

	@Test
	void testRedetermineVaultStateKeepsStateAdmittedMeanwhileOnError(@TempDir Path tmpDir) throws IOException {
		var notADirectory = Files.createFile(tmpDir.resolve("file"));
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenAnswer(_ -> {
			state.transition(VaultState.Value.LOCKED, VaultState.Value.PROCESSING); // an unlock is admitted during the check
			return notADirectory;
		});

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.PROCESSING, state.getValue());
	}

}
