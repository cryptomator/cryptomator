package org.cryptomator.ui.mainwindow;

import dagger.Lazy;
import org.apache.commons.lang3.SystemUtils;
import org.cryptomator.common.settings.Settings;
import org.cryptomator.ui.common.DefaultSceneFactory;

import javax.inject.Inject;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

@MainWindowScoped
public class MainWindowSceneFactory extends DefaultSceneFactory {

	protected static final KeyCodeCombination SHORTCUT_N = new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN);
	protected static final KeyCodeCombination SHORTCUT_O = new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN);
	protected static final KeyCodeCombination SHORTCUT_COMMA = new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN);
	protected static final KeyCodeCombination SHORTCUT_U = new KeyCodeCombination(KeyCode.U, KeyCombination.SHORTCUT_DOWN);
	protected static final KeyCodeCombination SHORTCUT_L = new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN);
	protected static final KeyCodeCombination SHORTCUT_I = new KeyCodeCombination(KeyCode.I, KeyCombination.SHORTCUT_DOWN);

	private final Stage window;
	private final Lazy<VaultListController> vaultListController;

	@Inject
	public MainWindowSceneFactory(Settings settings, @MainWindow Stage window, Lazy<VaultListController> vaultListController) {
		super(settings);
		this.window = window;
		this.vaultListController = vaultListController;
	}

	@Override
	protected void setupDefaultAccelerators(Scene scene, Stage stage) {
		if (!SystemUtils.IS_OS_WINDOWS) {
			scene.getAccelerators().put(SHORTCUT_W, window::close);
		}
		scene.getAccelerators().put(SHORTCUT_N, vaultListController.get()::didClickAddNewVault);
		scene.getAccelerators().put(SHORTCUT_O, vaultListController.get()::didClickAddExistingVault);
		scene.getAccelerators().put(SHORTCUT_COMMA, vaultListController.get()::showPreferences);
		scene.getAccelerators().put(SHORTCUT_U, vaultListController.get()::unlockSelectedVault);
		scene.getAccelerators().put(SHORTCUT_L, vaultListController.get()::lockSelectedVault);
		scene.getAccelerators().put(SHORTCUT_I, vaultListController.get()::showSelectedVaultOptions);
	}
}
