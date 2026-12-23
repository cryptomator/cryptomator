package org.cryptomator.ui.keyloading;

import org.cryptomator.ui.keyloading.masterkeyfile.MasterkeyFileLoadingStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class KeyLoadingStrategyTest {

	@Test
	void isMasterkeyFileVaultMatchesScheme() {
		Assertions.assertTrue(KeyLoadingStrategy.isMasterkeyFileVault(MasterkeyFileLoadingStrategy.SCHEME));
		Assertions.assertTrue(KeyLoadingStrategy.isMasterkeyFileVault(MasterkeyFileLoadingStrategy.SCHEME + ":some-key-id"));
	}

	@Test
	void isMasterkeyFileVaultRejectsOtherScheme() {
		Assertions.assertFalse(KeyLoadingStrategy.isMasterkeyFileVault("hub+https"));
	}

	@Test
	void isMasterkeyFileVaultRejectsNull() {
		Assertions.assertFalse(KeyLoadingStrategy.isMasterkeyFileVault(null));
	}

}
