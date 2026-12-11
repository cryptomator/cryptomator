package org.cryptomator.common.cloud;

import java.nio.file.Path;

/**
 * Metadata of one entry in a vault directory.
 *
 * @param relativePath Ciphertext path relative to the vault root
 * @param kind The kind of the entry
 * @param size Logical size in bytes (a placeholder reports its full size)
 * @param availability Whether the content is available locally
 * @param isLink True for symbolic links and junctions
 * @param insideVault True if the real path of the entry is inside the real path of the vault
 */
record VaultEntry(Path relativePath, VaultFileKind kind, long size, AvailabilityState availability, boolean isLink, boolean insideVault) {

}
