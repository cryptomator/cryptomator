package org.cryptomator.common.vaults;

import org.cryptomator.common.Constants;
import org.cryptomator.cryptofs.VaultConfigLoadException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaultConfigCacheTest {

	@Test
	void testReadConfigFromStorageRejectsFileAboveLimit(@TempDir Path vaultDir) throws IOException {
		Files.write(vaultDir.resolve(Constants.VAULTCONFIG_FILENAME), new byte[(int) VaultConfigCache.MAX_CONFIG_SIZE_BYTES + 1]);

		var e = assertThrows(VaultConfigLoadException.class, () -> VaultConfigCache.readConfigFromStorage(vaultDir));
		assertTrue(e.getMessage().contains("exceeds maximum size"));
	}

	@Test
	void testReadConfigFromStorageReadsFileAtLimit(@TempDir Path vaultDir) throws IOException {
		var content = new byte[(int) VaultConfigCache.MAX_CONFIG_SIZE_BYTES];
		Arrays.fill(content, (byte) 'a');
		Files.write(vaultDir.resolve(Constants.VAULTCONFIG_FILENAME), content);

		// not a valid token, but the failure must come from parsing, not from the size check
		var e = assertThrows(VaultConfigLoadException.class, () -> VaultConfigCache.readConfigFromStorage(vaultDir));
		assertFalse(e.getMessage().contains("exceeds maximum size"));
	}

	@Test
	void testReadConfigFromStorageMissingFile(@TempDir Path vaultDir) {
		assertThrows(NoSuchFileException.class, () -> VaultConfigCache.readConfigFromStorage(vaultDir));
	}

}
