package org.cryptomator.common.cloud;

import java.util.List;

/**
 * Decides which vault files to pin. Pure function, no file system access and no pin state changes.
 */
final class PinPlanner {

	private PinPlanner() {}

	/**
	 * @param tree The scanned vault
	 * @return All {@link VaultFileKind#CRITICAL CRITICAL} and {@link VaultFileKind#STRUCTURE STRUCTURE} entries that are no link and inside the vault; never a {@link VaultFileKind#CONTENT CONTENT} entry
	 */
	static List<VaultEntry> plan(VaultTree tree) {
		return tree.entries().stream() //
				.filter(e -> e.kind() == VaultFileKind.CRITICAL || e.kind() == VaultFileKind.STRUCTURE) //
				.filter(e -> !e.isLink() && e.insideVault()) //
				.toList();
	}
}
