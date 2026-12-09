package org.cryptomator.ui.vaultoptions;

import org.cryptomator.common.settings.WhenUnlocked;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.ui.common.FxController;
import org.cryptomator.ui.controls.NumericTextField;
import org.cryptomator.ui.health.HealthCheckComponent;

import javax.inject.Inject;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import java.util.ResourceBundle;
import java.util.function.IntSupplier;

@VaultOptionsScoped
public class GeneralVaultOptionsController implements FxController {

	private static final int VAULTNAME_TRUNCATE_THRESHOLD = 50;

	private final Stage window;
	private final Vault vault;
	private final HealthCheckComponent.Builder healthCheckWindow;
	private final ResourceBundle resourceBundle;

	public TextField vaultName;
	public CheckBox unlockOnStartupCheckbox;
	public ChoiceBox<WhenUnlocked> actionAfterUnlockChoiceBox;
	public CheckBox lockAfterTimeCheckbox;
	public NumericTextField lockTimeInMinutesTextField;

	private IdleTimeSecondsConverter idleTimeConverter;

	@Inject
	GeneralVaultOptionsController(@VaultOptionsWindow Stage window, @VaultOptionsWindow Vault vault, HealthCheckComponent.Builder healthCheckWindow, ResourceBundle resourceBundle) {
		this.window = window;
		this.vault = vault;
		this.healthCheckWindow = healthCheckWindow;
		this.resourceBundle = resourceBundle;
	}

	@FXML
	public void initialize() {
		vaultName.textProperty().set(vault.getVaultSettings().displayName.get());
		vaultName.focusedProperty().addListener(this::trimVaultNameOnFocusLoss);
		vaultName.setTextFormatter(new TextFormatter<>(this::checkVaultNameLength));
		unlockOnStartupCheckbox.selectedProperty().bindBidirectional(vault.getVaultSettings().unlockAfterStartup);
		actionAfterUnlockChoiceBox.getItems().addAll(WhenUnlocked.values());
		actionAfterUnlockChoiceBox.valueProperty().bindBidirectional(vault.getVaultSettings().actionAfterUnlock);
		actionAfterUnlockChoiceBox.setConverter(new WhenUnlockedConverter(resourceBundle));
		lockAfterTimeCheckbox.selectedProperty().bindBidirectional(vault.getVaultSettings().autoLockWhenIdle);
		this.idleTimeConverter = new IdleTimeSecondsConverter(vault.getVaultSettings().autoLockIdleSeconds::get);
		Bindings.bindBidirectional(lockTimeInMinutesTextField.textProperty(), vault.getVaultSettings().autoLockIdleSeconds, idleTimeConverter);
		lockTimeInMinutesTextField.focusedProperty().addListener(this::normalizeLockTimeOnFocusLoss);
		lockTimeInMinutesTextField.setOnAction(this::normalizeLockTimeOnAction);
	}

	private void normalizeLockTimeOnFocusLoss(Observable observable, Boolean wasFocussed, Boolean isFocussed) {
		if (!isFocussed) {
			normalizeLockTime();
		}
	}

	private void normalizeLockTimeOnAction(ActionEvent event) {
		normalizeLockTime();
	}

	/**
	 * Shows the stored value again, because a clamped or rejected input leaves a different text in the field.
	 * The converter passes the stored value through while doing so, since the bidirectional binding would otherwise
	 * parse the rendered text and overwrite the setting (e.g. 90 stored seconds are shown as "1" minute).
	 */
	private void normalizeLockTime() {
		idleTimeConverter.setPassThroughCurrentValue(true);
		try {
			lockTimeInMinutesTextField.setText(normalizedLockTimeText(idleTimeConverter, vault.getVaultSettings().autoLockIdleSeconds.get()));
		} finally {
			idleTimeConverter.setPassThroughCurrentValue(false);
		}
	}

	static String normalizedLockTimeText(IdleTimeSecondsConverter converter, int storedSeconds) {
		return converter.toString(storedSeconds);
	}

	private void trimVaultNameOnFocusLoss(Observable observable, Boolean wasFocussed, Boolean isFocussed) {
		var displayNameSetting = vault.getVaultSettings().displayName;
		if (!isFocussed) {
			var trimmed = vaultName.getText().trim();
			if (!trimmed.isEmpty()) {
				displayNameSetting.set(trimmed); //persist changes
			} else {
				vaultName.setText(displayNameSetting.get()); //revert changes
			}
		}
	}

	private TextFormatter.Change checkVaultNameLength(TextFormatter.Change change) {
		if (change.isContentChange() && change.getControlNewText().length() > VAULTNAME_TRUNCATE_THRESHOLD) {
			return null; // reject any change that would lead to a text exceeding threshold
		} else {
			return change;
		}
	}

	private static class WhenUnlockedConverter extends StringConverter<WhenUnlocked> {

		private final ResourceBundle resourceBundle;

		public WhenUnlockedConverter(ResourceBundle resourceBundle) {
			this.resourceBundle = resourceBundle;
		}

		@Override
		public String toString(WhenUnlocked obj) {
			return resourceBundle.getString(obj.getDisplayName());
		}

		@Override
		public WhenUnlocked fromString(String string) {
			throw new UnsupportedOperationException();
		}
	}

	static class IdleTimeSecondsConverter extends StringConverter<Number> {

		static final int MIN_MINUTES = 1;
		static final int MAX_MINUTES = 7 * 24 * 60; // one week

		private final IntSupplier currentSeconds;
		private boolean passThroughCurrentValue = false;

		IdleTimeSecondsConverter(IntSupplier currentSeconds) {
			this.currentSeconds = currentSeconds;
		}

		/**
		 * While enabled, {@link #fromString(String)} ignores its input and returns the stored value, which makes the
		 * write of the bidirectional binding a no-op. Used while the text field is re-rendered programmatically.
		 */
		void setPassThroughCurrentValue(boolean passThroughCurrentValue) {
			this.passThroughCurrentValue = passThroughCurrentValue;
		}

		boolean isPassThroughCurrentValue() {
			return passThroughCurrentValue;
		}

		@Override
		public String toString(Number seconds) {
			int minutes = seconds.intValue() / 60; // int-truncate
			return Integer.toString(minutes);
		}

		@Override
		public Number fromString(String string) {
			if (passThroughCurrentValue) {
				return currentSeconds.getAsInt(); // do not let re-rendering the text change the setting
			}
			try {
				int minutes = Integer.parseInt(string);
				return Math.clamp(minutes, MIN_MINUTES, MAX_MINUTES) * 60;
			} catch (NumberFormatException e) {
				return currentSeconds.getAsInt(); // keep the previous value, e.g. while the field is empty or out of int range
			}
		}
	}

	public void startHealthCheck() {
		healthCheckWindow.vault(vault).owner(window).build().showHealthCheckWindow();
	}
}
