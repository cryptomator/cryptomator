package org.cryptomator.common.cloud;

import java.nio.file.Path;
import java.util.List;

/**
 * Metadata snapshot of a vault directory. Contains ciphertext paths only.
 *
 * @param vaultRoot the vault directory
 * @param entries the visited entries
 * @param failed paths relative to the vault root that could not be visited; the snapshot is incomplete if this is not empty
 */
record VaultTree(Path vaultRoot, List<VaultEntry> entries, List<Path> failed) {

	VaultTree(Path vaultRoot, List<VaultEntry> entries) {
		this(vaultRoot, entries, List.of());
	}
}
