package org.cryptomator.ui.health;

import dagger.Lazy;
import org.cryptomator.common.cloud.CloudErrorClassifier;
import org.cryptomator.common.cloud.PlaceholderDetector;
import org.cryptomator.common.cloud.UnlockFailureKind;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.common.vaults.VaultConfigCache;
import org.cryptomator.cryptofs.VaultConfig;
import org.cryptomator.cryptofs.VaultConfigLoadException;
import org.cryptomator.cryptofs.VaultKeyInvalidException;
import org.cryptomator.cryptolib.api.Masterkey;
import org.cryptomator.ui.common.FxController;
import org.cryptomator.ui.common.FxmlFile;
import org.cryptomator.ui.common.FxmlScene;
import org.cryptomator.ui.dialogs.Dialogs;
import org.cryptomator.ui.fxapp.FxApplicationWindows;
import org.cryptomator.ui.keyloading.KeyLoadingStrategy;
import org.cryptomator.ui.unlock.UnlockCancelledException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.inject.Inject;
import javax.inject.Named;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.stage.Stage;
import java.net.URI;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

@HealthCheckScoped
public class StartController implements FxController {

	private static final Logger LOG = LoggerFactory.getLogger(StartController.class);

	private final Stage window;
	private final Stage unlockWindow;
	private final Vault vault;
	private final VaultConfigCache vaultConfig;
	private final KeyLoadingStrategy keyLoadingStrategy;
	private final ExecutorService executor;
	private final AtomicReference<Masterkey> masterkeyRef;
	private final AtomicReference<VaultConfig> vaultConfigRef;
	private final Lazy<Scene> checkScene;
	private final FxApplicationWindows appWindows;
	private final PlaceholderDetector placeholderDetector;
	private final Dialogs dialogs;
	private volatile URI keyId;

	@Inject
	public StartController(@HealthCheckWindow Stage window, @HealthCheckWindow Vault vault, @HealthCheckWindow KeyLoadingStrategy keyLoadingStrategy, ExecutorService executor, AtomicReference<Masterkey> masterkeyRef, AtomicReference<VaultConfig> vaultConfigRef, @FxmlScene(FxmlFile.HEALTH_CHECK_LIST) Lazy<Scene> checkScene, FxApplicationWindows appWindows, @Named("unlockWindow") Stage unlockWindow, PlaceholderDetector placeholderDetector, Dialogs dialogs) {
		this.window = window;
		this.unlockWindow = unlockWindow;
		this.vault = vault;
		this.vaultConfig = vault.getVaultConfigCache();
		this.keyLoadingStrategy = keyLoadingStrategy;
		this.executor = executor;
		this.masterkeyRef = masterkeyRef;
		this.vaultConfigRef = vaultConfigRef;
		this.checkScene = checkScene;
		this.appWindows = appWindows;
		this.placeholderDetector = placeholderDetector;
		this.dialogs = dialogs;
	}

	@FXML
	public void close() {
		LOG.trace("StartController.close()");
		window.close();
	}

	@FXML
	public void next() {
		LOG.trace("StartController.next()");
		CompletableFuture.runAsync(this::loadKey, executor).whenCompleteAsync(this::loadedKey, Platform::runLater);
	}

	void loadKey() {
		assert !Platform.isFxApplicationThread();
		keyId = null;
		try {
			keyLoadingStrategy.use(this::verifyVaultConfig);
		} catch (VaultConfigLoadException | UnlockCancelledException e) {
			throw new LoadingFailedException(e);
		} catch (RuntimeException e) {
			throw isCloudFileUnavailable(e) ? new CloudFileUnavailableException(e) : e;
		}
	}

	// runs on the background thread, because it reads file attributes
	private boolean isCloudFileUnavailable(Throwable failure) {
		var criticalFiles = CloudErrorClassifier.criticalFiles(vault.getPath(), keyId);
		return CloudErrorClassifier.classify(failure, criticalFiles, placeholderDetector) == UnlockFailureKind.CLOUD_FILE_UNAVAILABLE;
	}

	private void verifyVaultConfig(KeyLoadingStrategy keyLoadingStrategy) throws VaultConfigLoadException {
		var unverifiedCfg = vaultConfig.getUnchecked();
		keyId = unverifiedCfg.getKeyId();
		try (var masterkey = keyLoadingStrategy.loadKey(unverifiedCfg.getKeyId())) {
			var verifiedCfg = unverifiedCfg.verify(masterkey.getEncoded(), unverifiedCfg.allegedVaultVersion());
			vaultConfigRef.set(verifiedCfg);
			var old = masterkeyRef.getAndSet(masterkey.copy());
			if (old != null) {
				old.destroy();
			}
		}
	}

	void loadedKey(Void unused, Throwable exception) {
		assert Platform.isFxApplicationThread();
		if (exception instanceof CloudFileUnavailableException) {
			cloudFileUnavailable(exception.getCause());
		} else if (exception instanceof LoadingFailedException) {
			loadingKeyFailed(exception.getCause());
		} else if (exception != null) {
			loadingKeyFailed(exception);
		} else {
			LOG.debug("Loaded valid key");
			unlockWindow.close();
			window.setScene(checkScene.get());
		}
	}

	private void loadingKeyFailed(Throwable t) {
		switch (t) {
			case UnlockCancelledException e -> {} // ok // TODO: rename to _ with JEP 443
			case VaultKeyInvalidException e -> { // TODO: rename to _ with JEP 443
				LOG.error("Invalid key"); // TODO: specific error screen
				appWindows.showErrorWindow(e, window, null);
			}
			default -> {
				LOG.error("Failed to load key.", t);
				appWindows.showErrorWindow(t, window, null);
			}
		}
	}

	private void cloudFileUnavailable(Throwable t) {
		LOG.warn("A critical vault file is online-only and could not be read.", t);
		dialogs.prepareHealthCheckCloudFileUnavailable(window, vault.getDisplayName()).build().showAndWait();
	}

	/* internal types */

	private static class LoadingFailedException extends CompletionException {

		LoadingFailedException(Throwable cause) {
			super(cause);
		}
	}

	static class CloudFileUnavailableException extends LoadingFailedException {

		CloudFileUnavailableException(Throwable cause) {
			super(cause);
		}
	}
}
