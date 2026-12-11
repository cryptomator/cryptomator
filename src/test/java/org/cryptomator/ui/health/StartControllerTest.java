package org.cryptomator.ui.health;

import dagger.Lazy;
import org.cryptomator.common.cloud.FakeCloudFiles;
import org.cryptomator.common.settings.VaultSettings;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.common.vaults.VaultConfigCache;
import org.cryptomator.cryptofs.VaultConfig;
import org.cryptomator.cryptolib.api.InvalidPassphraseException;
import org.cryptomator.cryptolib.api.MasterkeyLoadingFailedException;
import org.cryptomator.ui.dialogs.Dialogs;
import org.cryptomator.ui.dialogs.SimpleDialog;
import org.cryptomator.ui.fxapp.FxApplicationWindows;
import org.cryptomator.ui.keyloading.KeyLoadingStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javafx.application.Platform;
import javafx.stage.Stage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

class StartControllerTest {

	private static final URI MASTERKEY_KEY_ID = URI.create("masterkeyfile:masterkey.cryptomator");
	private static final URI HUB_KEY_ID = URI.create("hub+https://hub.invalid/api/vaults/1");

	@TempDir
	Path vaultDir;

	private final Vault vault = Mockito.mock(Vault.class);
	private final VaultConfigCache configCache = Mockito.mock(VaultConfigCache.class);
	private final VaultConfig.UnverifiedVaultConfig unverifiedConfig = Mockito.mock(VaultConfig.UnverifiedVaultConfig.class);
	private final Dialogs dialogs = Mockito.mock(Dialogs.class);
	private final SimpleDialog.Builder dialogBuilder = Mockito.mock(SimpleDialog.Builder.class);
	private final SimpleDialog dialog = Mockito.mock(SimpleDialog.class);
	private final FxApplicationWindows appWindows = Mockito.mock(FxApplicationWindows.class);
	private final Stage window = Mockito.mock(Stage.class);
	private final FakeCloudFiles cloud = new FakeCloudFiles();
	private MockedStatic<Platform> platform;
	private Path configFile;
	private Path masterkeyFile;

	@BeforeEach
	void setup() {
		platform = Mockito.mockStatic(Platform.class);
		configFile = vaultDir.resolve("vault.cryptomator");
		masterkeyFile = vaultDir.resolve("masterkey.cryptomator");
		Mockito.when(vault.getPath()).thenReturn(vaultDir);
		Mockito.when(vault.getDisplayName()).thenReturn("vault");
		Mockito.when(vault.getVaultConfigCache()).thenReturn(configCache);
		Mockito.when(configCache.getUnchecked()).thenReturn(unverifiedConfig);
		Mockito.when(dialogs.prepareHealthCheckCloudFileUnavailable(window, "vault")).thenReturn(dialogBuilder);
		Mockito.when(dialogBuilder.build()).thenReturn(dialog);
	}

	@AfterEach
	void tearDown() {
		platform.close();
	}

	@Test
	void testUnreadableOnlineOnlyConfigShowsCloudFileUnavailable() {
		cloud.setAttributes(configFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		Mockito.when(configCache.getUnchecked()).thenThrow(new UncheckedIOException(new AccessDeniedException(configFile.toString())));

		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});

		assertCloudDialogShown();
	}

	@Test
	void testUnreadableLocalConfigKeepsGenericError() {
		Mockito.when(configCache.getUnchecked()).thenThrow(new UncheckedIOException(new AccessDeniedException(configFile.toString())));

		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});

		assertGenericErrorShown();
	}

	@Test
	void testUnreadableConfigWithUnknownStateKeepsGenericError() {
		cloud.makeUnreadable(configFile);
		Mockito.when(configCache.getUnchecked()).thenThrow(new UncheckedIOException(new AccessDeniedException(configFile.toString())));

		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});

		assertGenericErrorShown();
	}

	@Test
	void testUnreadableOnlineOnlyMasterkeyShowsCloudFileUnavailable() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		cloud.setAttributes(masterkeyFile, FakeCloudFiles.OFFLINE);

		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("I/O error", new AccessDeniedException(masterkeyFile.toString()));
		});

		assertCloudDialogShown();
	}

	@Test
	void testMasterkeyFailureIsJudgedByStateOfMasterkey() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		// the config is online-only, but the file that failed is local
		cloud.setAttributes(configFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);

		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("I/O error", new AccessDeniedException(masterkeyFile.toString()));
		});

		assertGenericErrorShown();
	}

	@Test
	void testHubVaultHasNoCriticalMasterkeyFile() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(HUB_KEY_ID);
		cloud.setAttributes(masterkeyFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);

		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("I/O error", new AccessDeniedException(masterkeyFile.toString()));
		});

		assertGenericErrorShown();
	}

	@Test
	void testContentErrorOfOnlineOnlyMasterkeyKeepsGenericError() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		cloud.setAttributes(masterkeyFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);

		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("Invalid key file");
		});

		assertGenericErrorShown();
	}

	@Test
	void testReadFailureOfOnlineOnlyConfigFromStorageShowsCloudFileUnavailable() throws IOException {
		useConfigCacheReadingFromStorage();
		// a directory can not be read as a file, the read error of the real read site names the file
		Files.createDirectory(configFile);
		cloud.setAttributes(configFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});
		assertCloudDialogShown();
	}

	@Test
	void testCorruptLocalConfigKeepsGenericError() throws IOException {
		useConfigCacheReadingFromStorage();
		Files.writeString(configFile, "corrupt", StandardCharsets.US_ASCII);
		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});
		assertGenericErrorShown();
	}

	@Test
	void testCorruptReadableOnlineOnlyConfigKeepsGenericError() throws IOException {
		useConfigCacheReadingFromStorage();
		Files.writeString(configFile, "corrupt", StandardCharsets.US_ASCII);
		cloud.setAttributes(configFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		loadKeyAndHandleResult(id -> {
			throw new AssertionError("no key must be requested");
		});
		assertGenericErrorShown();
	}

	@Test
	void testCorruptLocalMasterkeyKeepsGenericError() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("Invalid key file");
		});
		assertGenericErrorShown();
	}

	@Test
	void testWrongPasswordForOnlineOnlyMasterkeyKeepsGenericError() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		cloud.setAttributes(masterkeyFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		loadKeyAndHandleResult(id -> {
			throw new InvalidPassphraseException();
		});
		assertGenericErrorShown();
	}

	@Test
	void testUnreadableMasterkeyWithUnknownStateKeepsGenericError() {
		Mockito.when(unverifiedConfig.getKeyId()).thenReturn(MASTERKEY_KEY_ID);
		cloud.makeUnreadable(masterkeyFile);
		loadKeyAndHandleResult(id -> {
			throw new MasterkeyLoadingFailedException("I/O error", new AccessDeniedException(masterkeyFile.toString()));
		});
		assertGenericErrorShown();
	}

	private void useConfigCacheReadingFromStorage() {
		var settings = VaultSettings.withRandomId();
		settings.path.set(vaultDir);
		Mockito.when(vault.getVaultConfigCache()).thenReturn(new VaultConfigCache(settings));
	}

	private void loadKeyAndHandleResult(KeyLoadingStrategy keyLoadingStrategy) {
		@SuppressWarnings("unchecked") var checkScene = (Lazy<javafx.scene.Scene>) Mockito.mock(Lazy.class);
		var controller = new StartController(window, vault, keyLoadingStrategy, Mockito.mock(ExecutorService.class), new AtomicReference<>(), new AtomicReference<>(), checkScene, appWindows, Mockito.mock(Stage.class), cloud, dialogs);
		Throwable failure = Assertions.assertThrows(RuntimeException.class, controller::loadKey);
		// CompletableFuture.runAsync wraps exceptions that are no CompletionException
		var completionFailure = failure instanceof CompletionException ? failure : new CompletionException(failure);
		platform.when(Platform::isFxApplicationThread).thenReturn(true);
		controller.loadedKey(null, completionFailure);
	}

	private void assertCloudDialogShown() {
		Mockito.verify(dialog).showAndWait();
		Mockito.verify(appWindows, Mockito.never()).showErrorWindow(Mockito.any(), Mockito.any(), Mockito.any());
	}

	private void assertGenericErrorShown() {
		Mockito.verify(appWindows).showErrorWindow(Mockito.any(), Mockito.any(), Mockito.any());
		Mockito.verify(dialogs, Mockito.never()).prepareHealthCheckCloudFileUnavailable(Mockito.any(), Mockito.any());
	}

}
