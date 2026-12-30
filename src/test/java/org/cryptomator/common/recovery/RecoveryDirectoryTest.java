package org.cryptomator.common.recovery;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class RecoveryDirectoryTest {

	@Test
	public void testRecoveryDirectoryIsCreatedInsideVaultAndCleanedUpOnClose(@TempDir Path vaultDir) throws IOException {
		Path recoveryPath;
		try (RecoveryDirectory recoveryDirectory = RecoveryDirectory.create(vaultDir)) {
			recoveryPath = recoveryDirectory.getRecoveryPath();
			Assertions.assertEquals(vaultDir, recoveryPath.getParent());
			Assertions.assertTrue(Files.isDirectory(recoveryPath));

			Files.writeString(recoveryPath.resolve("masterkey.cryptomator"), "new-key");
			Files.writeString(vaultDir.resolve("masterkey.cryptomator"), "old-key");
			recoveryDirectory.moveRecoveredFile("masterkey.cryptomator");
		}

		Assertions.assertFalse(Files.exists(recoveryPath));
		Assertions.assertEquals("new-key", Files.readString(vaultDir.resolve("masterkey.cryptomator")));
	}

}
