package org.cryptomator.common.recovery;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.cryptomator.common.Constants.VAULTCONFIG_FILENAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BackupRestorerTest {

	private static final String BACKUP_FILENAME = VAULTCONFIG_FILENAME + ".12345678.bkup";
	private static final String OTHER_BACKUP_FILENAME = VAULTCONFIG_FILENAME + ".87654321.bkup";

	@Test
	void testRestoreIfBackupPresentRestoresRegularFile(@TempDir Path tmpDir) throws IOException {
		Files.writeString(tmpDir.resolve(BACKUP_FILENAME), "backup");

		BackupRestorer.restoreIfBackupPresent(tmpDir, VAULTCONFIG_FILENAME);

		assertEquals("backup", Files.readString(tmpDir.resolve(VAULTCONFIG_FILENAME)));
	}

	@Test
	void testRestoreIfBackupPresentRestoresNewestRegularFile(@TempDir Path tmpDir) throws IOException {
		Path olderBackup = Files.writeString(tmpDir.resolve(BACKUP_FILENAME), "older backup");
		Files.setLastModifiedTime(olderBackup, FileTime.from(Instant.now().minus(1, ChronoUnit.HOURS)));
		Files.writeString(tmpDir.resolve(OTHER_BACKUP_FILENAME), "newer backup");

		BackupRestorer.restoreIfBackupPresent(tmpDir, VAULTCONFIG_FILENAME);

		assertEquals("newer backup", Files.readString(tmpDir.resolve(VAULTCONFIG_FILENAME)));
	}

	@Test
	void testRestoreIfBackupPresentIgnoresSymlink(@TempDir Path tmpDir) throws IOException {
		Path vaultDir = Files.createDirectory(tmpDir.resolve("vault"));
		Path fileOutsideVault = Files.writeString(tmpDir.resolve("outside.txt"), "outside");
		createSymlinkOrAbort(vaultDir.resolve(BACKUP_FILENAME), fileOutsideVault);

		BackupRestorer.restoreIfBackupPresent(vaultDir, VAULTCONFIG_FILENAME);

		assertFalse(Files.exists(vaultDir.resolve(VAULTCONFIG_FILENAME), LinkOption.NOFOLLOW_LINKS));
	}

	@Test
	void testRestoreIfBackupPresentPrefersRegularFileOverNewerSymlink(@TempDir Path tmpDir) throws IOException {
		Path vaultDir = Files.createDirectory(tmpDir.resolve("vault"));
		Path backup = Files.writeString(vaultDir.resolve(BACKUP_FILENAME), "backup");
		Files.setLastModifiedTime(backup, FileTime.from(Instant.now().minus(1, ChronoUnit.HOURS)));
		Path fileOutsideVault = Files.writeString(tmpDir.resolve("outside.txt"), "outside");
		createSymlinkOrAbort(vaultDir.resolve(OTHER_BACKUP_FILENAME), fileOutsideVault);

		BackupRestorer.restoreIfBackupPresent(vaultDir, VAULTCONFIG_FILENAME);

		assertEquals("backup", Files.readString(vaultDir.resolve(VAULTCONFIG_FILENAME)));
	}

	@Test
	void testRestoreIfBackupPresentIgnoresDirectory(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(BACKUP_FILENAME));

		BackupRestorer.restoreIfBackupPresent(tmpDir, VAULTCONFIG_FILENAME);

		assertFalse(Files.exists(tmpDir.resolve(VAULTCONFIG_FILENAME), LinkOption.NOFOLLOW_LINKS));
	}

	private static void createSymlinkOrAbort(Path link, Path target) {
		try {
			Files.createSymbolicLink(link, target);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("Creating symbolic links is not supported here: " + e);
		}
	}

}
