package org.cryptomator.common.cloud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

class OfflineStructureStringsTest {

	private static final Pattern PLACEHOLDER = Pattern.compile("%d");
	private static final Pattern WIN32_CODE_OR_PATH = Pattern.compile("0x|[A-Za-z]:\\\\|\\\\\\\\|%s");

	@ParameterizedTest
	@CsvSource({ //
			"vaultOptions.general.keepStructureOffline, 0", //
			"vaultOptions.general.keepStructureOffline.description, 0", //
			"vaultOptions.general.keepStructureOffline.unsupported, 0", //
			"vaultOptions.general.keepStructureOffline.running, 0", //
			"vaultOptions.general.keepStructureOffline.confirmed, 1", //
			"vaultOptions.general.keepStructureOffline.incomplete, 3", //
			"vaultOptions.general.keepStructureOffline.reset, 1", //
			"vaultOptions.general.keepStructureOffline.resetIncomplete, 2", //
			"vaultOptions.general.keepStructureOffline.error, 0"})
	void testEnglishTextExistsWithExpectedPlaceholdersAndNoTechnicalDetails(String key, int placeholders) {
		var text = ResourceBundle.getBundle("i18n.strings", Locale.ROOT).getString(key);

		Assertions.assertFalse(text.isBlank());
		Assertions.assertEquals(placeholders, PLACEHOLDER.matcher(text).results().count());
		Assertions.assertFalse(WIN32_CODE_OR_PATH.matcher(text).find());
	}
}
