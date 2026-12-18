package org.cryptomator.ui.mainwindow;

import org.cryptomator.common.Environment;
import org.cryptomator.common.settings.Settings;
import org.cryptomator.common.settings.SettingsProvider;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.common.vaults.VaultComponent;
import org.cryptomator.common.vaults.VaultListManager;
import org.cryptomator.integrations.mount.MountService;
import org.cryptomator.ui.addvaultwizard.AddVaultWizardComponent;
import org.cryptomator.ui.common.VaultService;
import org.cryptomator.ui.dialogs.Dialogs;
import org.cryptomator.ui.fxapp.FxFSEventList;
import org.cryptomator.ui.fxapp.FxApplicationWindows;
import org.cryptomator.ui.preferences.SelectedPreferencesTab;
import org.cryptomator.ui.recoverykey.RecoveryKeyComponent;
import org.cryptomator.ui.vaultoptions.SelectedVaultOptionsTab;
import org.cryptomator.ui.vaultoptions.VaultOptionsComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.stage.Stage;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;

class VaultListControllerTest {

	private final Stage mainWindow = Mockito.mock(Stage.class);
	private final ObservableList<Vault> vaults = FXCollections.observableArrayList();
	private final ObjectProperty<Vault> selectedVault = Mockito.mock(ObjectProperty.class);
	private final VaultListCellFactory cellFactory = Mockito.mock(VaultListCellFactory.class);
	private final VaultService vaultService = Mockito.mock(VaultService.class);
	private final AddVaultWizardComponent.Builder addVaultWizard = Mockito.mock(AddVaultWizardComponent.Builder.class);
	private final VaultListManager vaultListManager = Mockito.mock(VaultListManager.class);
	private final ResourceBundle resourceBundle = ResourceBundle.getBundle("i18n.strings", Locale.ROOT);
	private final FxApplicationWindows appWindows = Mockito.mock(FxApplicationWindows.class);
	private final Dialogs dialogs = Mockito.mock(Dialogs.class);
	private final RecoveryKeyComponent.Factory recoveryKeyWindow = Mockito.mock(RecoveryKeyComponent.Factory.class);
	private final VaultComponent.Factory vaultComponentFactory = Mockito.mock(VaultComponent.Factory.class);
	private final VaultOptionsComponent.Factory vaultOptionsWindow = Mockito.mock(VaultOptionsComponent.Factory.class);
	private final List<MountService> mountServices = List.of();
	private final FxFSEventList fxFSEventList = Mockito.mock(FxFSEventList.class);
	private final ExecutorService executor = Mockito.mock(ExecutorService.class);
	private VaultListController controller;

	@BeforeEach
	void setup() {
		Mockito.when(fxFSEventList.unreadEventsProperty()).thenReturn(new SimpleBooleanProperty());
		Settings settings = Settings.create(Mockito.mock(SettingsProvider.class), Mockito.mock(Environment.class));
		controller = new VaultListController(mainWindow, vaults, selectedVault, cellFactory, vaultService, addVaultWizard, vaultListManager, resourceBundle, //
				appWindows, settings, dialogs, recoveryKeyWindow, vaultComponentFactory, vaultOptionsWindow, mountServices, fxFSEventList, executor);
	}

	private Vault selectedVault(boolean locked, boolean unlocked) {
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.isLocked()).thenReturn(locked);
		Mockito.when(vault.isUnlocked()).thenReturn(unlocked);
		Mockito.when(selectedVault.get()).thenReturn(vault);
		return vault;
	}

	@Test
	void unlockShortcutStartsUnlockWorkflowForLockedVault() {
		var vault = selectedVault(true, false);

		controller.unlockSelectedVault();

		Mockito.verify(appWindows).startUnlockWorkflow(vault, mainWindow);
	}

	@Test
	void unlockShortcutIgnoresUnlockedVault() {
		selectedVault(false, true);

		controller.unlockSelectedVault();

		Mockito.verifyNoInteractions(appWindows);
	}

	@Test
	void unlockShortcutIgnoresMissingSelection() {
		controller.unlockSelectedVault();

		Mockito.verifyNoInteractions(appWindows);
	}

	@Test
	void lockShortcutStartsLockWorkflowForUnlockedVault() {
		var vault = selectedVault(false, true);

		controller.lockSelectedVault();

		Mockito.verify(appWindows).startLockWorkflow(vault, mainWindow);
	}

	@Test
	void lockShortcutIgnoresLockedVault() {
		selectedVault(true, false);

		controller.lockSelectedVault();

		Mockito.verifyNoInteractions(appWindows);
	}

	@Test
	void lockShortcutIgnoresMissingSelection() {
		controller.lockSelectedVault();

		Mockito.verifyNoInteractions(appWindows);
	}

	@Test
	void optionsShortcutOpensOptionsOfSelectedVault() {
		var vault = selectedVault(true, false);
		var options = Mockito.mock(VaultOptionsComponent.class);
		Mockito.when(vaultOptionsWindow.create(vault)).thenReturn(options);

		controller.showSelectedVaultOptions();

		Mockito.verify(options).showVaultOptionsWindow(SelectedVaultOptionsTab.ANY);
	}

	@Test
	void optionsShortcutIgnoresMissingSelection() {
		controller.showSelectedVaultOptions();

		Mockito.verifyNoInteractions(vaultOptionsWindow);
	}

	@Test
	void preferencesShortcutOpensPreferences() {
		controller.showPreferences();

		Mockito.verify(appWindows).showPreferencesWindow(SelectedPreferencesTab.ANY);
	}

}
