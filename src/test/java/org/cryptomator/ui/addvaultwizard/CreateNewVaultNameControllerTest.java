package org.cryptomator.ui.addvaultwizard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class CreateNewVaultNameControllerTest {

	@ParameterizedTest
	@ValueSource(strings = {"con", "COM9", " LPT1 "})
	public void testReservedNamesAreInvalidOnlyOnWindows(String name) {
		Assertions.assertFalse(CreateNewVaultNameController.isValidVaultName(name, true));
		Assertions.assertTrue(CreateNewVaultNameController.isValidVaultName(name, false));
	}

	@ParameterizedTest
	@ValueSource(strings = {"My Vault-1", "CONSOLE", "COM10"})
	public void testOtherNamesAreValidOnWindows(String name) {
		Assertions.assertTrue(CreateNewVaultNameController.isValidVaultName(name, true));
	}

}
