package org.cryptomator.ui.addvaultwizard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class CreateNewVaultNameControllerTest {

	@ParameterizedTest
	@ValueSource(strings = {"vault", "My Vault-1", "t\u00E4st", "CONSOLE", "COM10", "LPT0", "nul1", "x"})
	public void testValidNames(String name) {
		Assertions.assertTrue(CreateNewVaultNameController.isValidVaultName(name));
	}

	@ParameterizedTest
	@ValueSource(strings = {"CON", "con", "Nul", "AUX", "PRN", "COM1", "com9", "LPT1", "lpt9", " CON ", "", " ", "a.b", "a/b", "a:b"})
	public void testInvalidNames(String name) {
		Assertions.assertFalse(CreateNewVaultNameController.isValidVaultName(name));
	}

	@ParameterizedTest
	@ValueSource(ints = {255})
	public void testMaxLengthIsAccepted(int length) {
		Assertions.assertTrue(CreateNewVaultNameController.isValidVaultName("a".repeat(length)));
	}

	@ParameterizedTest
	@ValueSource(ints = {256, 300})
	public void testTooLongNamesAreRejected(int length) {
		Assertions.assertFalse(CreateNewVaultNameController.isValidVaultName("a".repeat(length)));
	}

}
