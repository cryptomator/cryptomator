package org.cryptomator.ui.unlock;

import dagger.Lazy;
import org.cryptomator.common.UnsupportedScryptParametersException;
import org.cryptomator.common.cloud.CloudErrorClassifier;
import org.cryptomator.common.cloud.PlaceholderDetector;
import org.cryptomator.common.cloud.UnlockFailureKind;
import org.cryptomator.common.mount.ConflictingMountServiceException;
import org.cryptomator.common.mount.FSKitExtensionSwitchedOffException;
import org.cryptomator.common.mount.IllegalMountPointException;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.cryptolib.api.CryptoException;
import org.cryptomator.cryptolib.api.MasterkeyLoadingFailedException;
import org.cryptomator.integrations.mount.MountFailedException;
import org.cryptomator.ui.common.FxmlFile;
import org.cryptomator.ui.common.FxmlScene;
import org.cryptomator.ui.common.VaultService;
import org.cryptomator.ui.dialogs.Dialogs;
import org.cryptomator.ui.fxapp.FxApplicationWindows;
import org.cryptomator.ui.fxapp.PrimaryStage;
import org.cryptomator.ui.keyloading.KeyLoadingStrategy;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.inject.Inject;
import javax.inject.Named;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.concurrent.Task;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.ReadOnlyFileSystemException;

/**
 * A multi-step task that consists of background activities as well as user interaction.
 * <p>
 * This class runs the unlock process and controls when to display which UI.
 */
@UnlockScoped
public class UnlockWorkflow extends Task<Void> {

	private static final Logger LOG = LoggerFactory.getLogger(UnlockWorkflow.class);

	private final Stage mainWindow;
	private final Stage window;
	private final Stage owner;
	private final Vault vault;
	private final VaultService vaultService;
	private final Lazy<Scene> successScene;
	private final Lazy<Scene> invalidMountPointScene;
	private final Lazy<Scene> restartRequiredScene;
	private final FxApplicationWindows appWindows;
	private final KeyLoadingStrategy keyLoadingStrategy;
	private final ObjectProperty<IllegalMountPointException> illegalMountPointException;
	private final Dialogs dialogs;
	private final PlaceholderDetector placeholderDetector;
	private volatile boolean cloudFileUnavailable;

	@Inject
	UnlockWorkflow(@PrimaryStage Stage mainWindow, //
				   @UnlockWindow Stage window, //
				   @Nullable @Named("unlockWindowOwner") Stage owner, //
				   @UnlockWindow Vault vault, //
				   VaultService vaultService, //
				   @FxmlScene(FxmlFile.UNLOCK_SUCCESS) Lazy<Scene> successScene, //
				   @FxmlScene(FxmlFile.UNLOCK_INVALID_MOUNT_POINT) Lazy<Scene> invalidMountPointScene, //
				   @FxmlScene(FxmlFile.UNLOCK_REQUIRES_RESTART) Lazy<Scene> restartRequiredScene, //
				   FxApplicationWindows appWindows, //
				   @UnlockWindow KeyLoadingStrategy keyLoadingStrategy, //
				   @UnlockWindow ObjectProperty<IllegalMountPointException> illegalMountPointException, //
				   Dialogs dialogs, //
				   PlaceholderDetector placeholderDetector) {
		this.mainWindow = mainWindow;
		this.window = window;
		this.owner = owner;
		this.vault = vault;
		this.vaultService = vaultService;
		this.successScene = successScene;
		this.invalidMountPointScene = invalidMountPointScene;
		this.restartRequiredScene = restartRequiredScene;
		this.appWindows = appWindows;
		this.keyLoadingStrategy = keyLoadingStrategy;
		this.illegalMountPointException = illegalMountPointException;
		this.dialogs = dialogs;
		this.placeholderDetector = placeholderDetector;
	}

	@Override
	protected Void call() throws InterruptedException, IOException, CryptoException, MountFailedException {
		try {
			keyLoadingStrategy.use(vault::unlock);
			return null;
		} catch (UnlockCancelledException e) {
			cancel(false); // set Tasks state to cancelled
			return null;
		} catch (IOException | RuntimeException | MountFailedException e) {
			cloudFileUnavailable = isCloudFileUnavailable(e);
			throw e;
		} catch (Exception e) {
			cloudFileUnavailable = isCloudFileUnavailable(e);
			throw new IllegalStateException("Unexpected exception type", e);
		} finally {
			vault.finishProcessing();
		}
	}

	private void handleIllegalMountPointError(IllegalMountPointException impe) {
		Platform.runLater(() -> {
			illegalMountPointException.set(impe);
			window.setScene(invalidMountPointScene.get());
			window.show();
		});
	}

	private void handleConflictingMountServiceException() {
		Platform.runLater(() -> {
			window.setScene(restartRequiredScene.get());
			window.show();
		});
	}

	private void handleGenericError(Throwable e) {
		LOG.error("Unlock failed for technical reasons.", e);
		appWindows.showErrorWindow(e, window, null);
	}

	@Override
	protected void succeeded() {
		LOG.info("Unlock of '{}' succeeded.", vault.getDisplayName());

		if (!vault.isUnlocked()) {
			LOG.info("Volume of '{}' ended before its unlock completed.", vault.getDisplayName());
			Platform.runLater(window::close);
			return;
		}

		switch (vault.getVaultSettings().actionAfterUnlock.get()) {
			case ASK -> Platform.runLater(() -> {
				window.setScene(successScene.get());
				window.show();
				double x = mainWindow.getX() + (mainWindow.getWidth() - window.getWidth()) / 2;
				double y = mainWindow.getY() + (mainWindow.getHeight() - window.getHeight()) / 2;
				if(!mainWindow.isShowing()) {
					Screen screen = Screen.getScreensForRectangle(mainWindow.getX(), mainWindow.getY(), mainWindow.getWidth(), mainWindow.getHeight())
							.stream()
							.findFirst()
							.orElse(Screen.getPrimary());
					Rectangle2D bounds = screen.getVisualBounds();
					x = bounds.getMinX() + (bounds.getWidth() - window.getWidth()) / 2;
					y = bounds.getMinY() + (bounds.getHeight() - window.getHeight()) / 2;
				}
				window.setX(x);
				window.setY(y);
			});
			case REVEAL -> {
				Platform.runLater(window::close);
				vaultService.reveal(vault);
			}
			case IGNORE -> Platform.runLater(window::close);
		}
	}

	// runs on the background thread, because it reads file attributes and the vault config
	private boolean isCloudFileUnavailable(Throwable failure) {
		URI keyId = null;
		try {
			keyId = vault.getVaultConfigCache().get().getKeyId();
		} catch (IOException e) {
			LOG.debug("Unable to read key id of vault config.", e);
		}
		var criticalFiles = CloudErrorClassifier.criticalFiles(vault.getPath(), keyId);
		return CloudErrorClassifier.classify(failure, criticalFiles, placeholderDetector) == UnlockFailureKind.CLOUD_FILE_UNAVAILABLE;
	}

	@Override
	protected void failed() {
		LOG.info("Unlock of '{}' failed.", vault.getDisplayName());
		Throwable throwable = super.getException();
		switch (throwable) {
			case IllegalMountPointException e -> handleIllegalMountPointError(e);
			case ConflictingMountServiceException _ -> handleConflictingMountServiceException();
			case ReadOnlyFileSystemException _ -> handleReadOnlyFileSystem();
			case FSKitExtensionSwitchedOffException _ -> handleExtensionSwitchedOff();
			case MasterkeyLoadingFailedException e when e.getCause() instanceof UnsupportedScryptParametersException uspe -> handleUnsupportedScryptParameters(uspe);
			case Throwable _ when cloudFileUnavailable -> handleCloudFileUnavailable(throwable);
			default -> handleGenericError(throwable);
		}
	}

	private void handleReadOnlyFileSystem() {
		var readOnlyDialog = dialogs.prepareRetryIfReadonlyDialog(mainWindow, stage -> {
			stage.close();
			vault.getVaultSettings().usesReadOnlyMode.set(true);
			appWindows.startUnlockWorkflow(vault, owner);
		}).build();

		Platform.runLater(readOnlyDialog::showAndWait);
	}

	private void handleExtensionSwitchedOff() {
		var extensionSwitchedOffDialog = dialogs.prepareFSKitExtensionSwitchedOffDialog(mainWindow, vault, stage -> {
			stage.close();
			appWindows.startUnlockWorkflow(vault, owner);
		}).build();

		Platform.runLater(() -> {
			window.close();
			extensionSwitchedOffDialog.showAndWait();
		});
	}

	private void handleUnsupportedScryptParameters(UnsupportedScryptParametersException e) {
		LOG.warn("Rejected masterkey file of '{}': {}", vault.getDisplayName(), e.getMessage());
		var dialog = dialogs.prepareUnsupportedScryptParameters(mainWindow, "unlock.error.title", vault.getDisplayName()).build();
		Platform.runLater(() -> {
			window.close();
			dialog.showAndWait();
		});
	}

	private void handleCloudFileUnavailable(Throwable throwable) {
		LOG.warn("A critical vault file is online-only and could not be read.", throwable);
		var dialog = dialogs.prepareCloudFileUnavailable(mainWindow, "unlock.error.title", vault.getDisplayName()).build();
		Platform.runLater(() -> {
			window.close();
			dialog.showAndWait();
		});
	}

	@Override
	protected void cancelled() {
		LOG.debug("Unlock of '{}' canceled.", vault.getDisplayName());
	}

}
