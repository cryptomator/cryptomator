package org.cryptomator.ui.vaultoptions;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

	@Test
	@DisplayName("values are not passed through by default")
	public void testPassThroughDisabledByDefault() {
		Assertions.assertFalse(converter.isPassThroughCurrentValue());
	}

	@Nested
	@DisplayName("with a stored value that is not a whole number of minutes")
	class WithPartialMinute {

		private final GeneralVaultOptionsController.IdleTimeSecondsConverter converter = new GeneralVaultOptionsController.IdleTimeSecondsConverter(() -> 90);

		@Test
		@DisplayName("90s are shown as 1 minute")
		public void testToString() {
			Assertions.assertEquals("1", converter.toString(90));
		}

		@ParameterizedTest
		@DisplayName("re-rendering the shown text keeps the stored value")
		@CsvSource(value = {"1", "''"})
		public void testPassThroughKeepsCurrentValue(String text) {
			converter.setPassThroughCurrentValue(true);
			try {
				Assertions.assertEquals(90, converter.fromString(text));
			} finally {
				converter.setPassThroughCurrentValue(false);
			}
		}

		@Test
		@DisplayName("editing still changes the value")
		public void testUserInputStillApplies() {
			Assertions.assertEquals(60, converter.fromString("1"));
		}

		@Test
		@DisplayName("editing is still clamped")
		public void testUserInputStillClamped() {
			Assertions.assertEquals(604800, converter.fromString("10081"));
		}

	}

}
