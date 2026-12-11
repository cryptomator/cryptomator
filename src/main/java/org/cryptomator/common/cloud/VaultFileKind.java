package org.cryptomator.common.cloud;

/**
 * Role of a file inside a vault of format 8.
 */
enum VaultFileKind {

	/** Needed to unlock the vault. */
	CRITICAL,
	/** Needed to browse the directory structure. */
	STRUCTURE,
	/** Encrypted file content. */
	CONTENT,
	/** Backups, directories, unknown files. */
	OTHER
}
