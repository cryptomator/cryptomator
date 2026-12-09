package org.cryptomator.ui.vaultoptions;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class IdleTimeSecondsConverterTest {

	private final GeneralVaultOptionsController.IdleTimeSecondsConverter converter = new GeneralVaultOptionsController.IdleTimeSecondsConverter(() -> 1800);

	@ParameterizedTest
	@DisplayName("valid minutes are converted to seconds")
	@CsvSource({"1,60", "30,1800", "10080,604800"})
	public void testValidInput(String text, int expectedSeconds) {
		Assertions.assertEquals(expectedSeconds, converter.fromString(text));
	}

	@ParameterizedTest
	@DisplayName("out-of-range minutes are clamped")
	@CsvSource({"0,60", "-5,60", "10081,604800", "35791395,604800", "2147483647,604800"})
	public void testClampedInput(String text, int expectedSeconds) {
		Assertions.assertEquals(expectedSeconds, converter.fromString(text));
	}

	@ParameterizedTest
	@DisplayName("empty or unparsable input keeps the current value")
	@CsvSource(value = {"''", "abc", "99999999999"})
	public void testKeepsCurrentValue(String text) {
		Assertions.assertEquals(1800, converter.fromString(text));
	}

	@Test
	@DisplayName("seconds are shown as minutes")
	public void testToString() {
		Assertions.assertEquals("30", converter.toString(1800));
	}

	@ParameterizedTest
	@DisplayName("the text shown after editing matches the stored value")
	@CsvSource(value = {"1,1", "30,30", "10080,10080", "10081,10080", "0,1", "-5,1", "abc,30", "'',30"})
	public void testNormalizedLockTimeText(String typedText, String expectedText) {
		int storedSeconds = converter.fromString(typedText).intValue();
		Assertions.assertEquals(expectedText, GeneralVaultOptionsController.normalizedLockTimeText(converter, storedSeconds));
	}

}
