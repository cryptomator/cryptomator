package org.cryptomator.ui.vaultoptions;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class IdleTimeSecondsConverterTest {

	private final GeneralVaultOptionsController.IdleTimeSecondsConverter converter = new GeneralVaultOptionsController.IdleTimeSecondsConverter(() -> 1800);

	@Test
	@DisplayName("valid minutes are converted to seconds")
	public void testValidInput() {
		Assertions.assertEquals(300, converter.fromString("5"));
	}

	@ParameterizedTest
	@DisplayName("out-of-range minutes are clamped")
	@CsvSource({"0,60", "10081,604800"})
	public void testClampedInput(String text, int expectedSeconds) {
		Assertions.assertEquals(expectedSeconds, converter.fromString(text));
	}

	@ParameterizedTest
	@DisplayName("empty or unparsable input keeps the current value")
	@CsvSource(value = {"''", "99999999999"})
	public void testKeepsCurrentValue(String text) {
		Assertions.assertEquals(1800, converter.fromString(text));
	}

}
