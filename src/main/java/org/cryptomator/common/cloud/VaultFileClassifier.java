package org.cryptomator.common.cloud;

import org.cryptomator.common.Constants;

import java.nio.file.Path;
import java.util.Set;

import static org.cryptomator.cryptofs.common.Constants.CRYPTOMATOR_FILE_SUFFIX;
import static org.cryptomator.cryptofs.common.Constants.DATA_DIR_NAME;
import static org.cryptomator.cryptofs.common.Constants.DIR_FILE_NAME;
import static org.cryptomator.cryptofs.common.Constants.DIR_ID_BACKUP_FILE_NAME;
import static org.cryptomator.cryptofs.common.Constants.INFLATED_FILE_NAME;
import static org.cryptomator.cryptofs.common.Constants.SYMLINK_FILE_NAME;

/**
 * Classifies vault files by name and location (vault format 8). Pure function, no file system access.
 */
final class VaultFileClassifier {

	private static final Set<String> STRUCTURE_NAMES = Set.of(DIR_FILE_NAME, DIR_ID_BACKUP_FILE_NAME, INFLATED_FILE_NAME, SYMLINK_FILE_NAME);

	private VaultFileClassifier() {}

	/**
	 * @param relativeToVaultRoot Path of the entry relative to the vault root
	 * @param isDirectory Whether the entry is a directory
	 * @param keyFiles Paths relative to the vault root of the key files named by the vault config (the masterkey file, empty for Hub vaults)
	 * @return The kind of the entry: {@code CRITICAL} for the vault config and the key files, {@code STRUCTURE} and {@code CONTENT} below the data directory, otherwise {@code OTHER}
	 */
	static VaultFileKind classify(Path relativeToVaultRoot, boolean isDirectory, Set<Path> keyFiles) {
		if (isDirectory || relativeToVaultRoot.getFileName() == null) {
			return VaultFileKind.OTHER;
		}
		int count = relativeToVaultRoot.getNameCount();
		String name = relativeToVaultRoot.getFileName().toString();
		if (count >= 3 && relativeToVaultRoot.getName(0).toString().equals(DATA_DIR_NAME)) {
			if (STRUCTURE_NAMES.contains(name)) {
				return VaultFileKind.STRUCTURE;
			} else if (name.endsWith(CRYPTOMATOR_FILE_SUFFIX)) { // includes contents.c9r
				return VaultFileKind.CONTENT;
			}
		}
		if (count == 1 && name.equals(Constants.VAULTCONFIG_FILENAME) || keyFiles.contains(relativeToVaultRoot)) {
			return VaultFileKind.CRITICAL;
		}
		return VaultFileKind.OTHER;
	}
}
