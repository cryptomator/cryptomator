package org.cryptomator.ui.mainwindow;

import dagger.Lazy;
import org.cryptomator.common.settings.Settings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javafx.collections.FXCollections;
import javafx.collections.ObservableMap;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

class MainWindowSceneFactoryTest {

	private final Settings settings = Mockito.mock(Settings.class);
	private final Stage window = Mockito.mock(Stage.class);
	private final Stage stage = Mockito.mock(Stage.class);
	private final Scene scene = Mockito.mock(Scene.class);
	private final VaultListController vaultListController = Mockito.mock(VaultListController.class);
	private final ObservableMap<KeyCombination, Runnable> accelerators = FXCollections.observableHashMap();

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setup() {
		Lazy<VaultListController> lazyController = Mockito.mock(Lazy.class);
		Mockito.when(lazyController.get()).thenReturn(vaultListController);
		Mockito.when(scene.getAccelerators()).thenReturn(accelerators);
		var factory = new MainWindowSceneFactory(settings, window, lazyController);
		factory.setupDefaultAccelerators(scene, stage);
	}

	private static KeyCodeCombination shortcut(KeyCode keyCode) {
		return new KeyCodeCombination(keyCode, KeyCombination.SHORTCUT_DOWN);
	}

	@Test
	void registersShortcutsForCommonVaultActions() {
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.N)));
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.O)));
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.COMMA)));
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.U)));
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.L)));
		Assertions.assertTrue(accelerators.containsKey(shortcut(KeyCode.I)));
	}

	@Test
	void preferencesShortcutInvokesController() {
		accelerators.get(shortcut(KeyCode.COMMA)).run();

		Mockito.verify(vaultListController).showPreferences();
	}

	@Test
	void unlockShortcutInvokesController() {
		accelerators.get(shortcut(KeyCode.U)).run();

		Mockito.verify(vaultListController).unlockSelectedVault();
	}

	@Test
	void lockShortcutInvokesController() {
		accelerators.get(shortcut(KeyCode.L)).run();

		Mockito.verify(vaultListController).lockSelectedVault();
	}

	@Test
	void optionsShortcutInvokesController() {
		accelerators.get(shortcut(KeyCode.I)).run();

		Mockito.verify(vaultListController).showSelectedVaultOptions();
	}

}
