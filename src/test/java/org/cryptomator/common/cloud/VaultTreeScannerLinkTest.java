package org.cryptomator.common.cloud;

import org.apache.commons.lang3.SystemUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

// FAKE-TEST: real links in a JUnit temp dir, availability from an in-memory fake
class VaultTreeScannerLinkTest {

	@TempDir
	Path tmp;

	private VaultEntry find(VaultTree tree, String relative) {
		return tree.entries().stream().filter(e -> e.relativePath().equals(Path.of(relative))).findFirst().orElse(null);
	}

	private Path newVaultWithOutside() throws IOException {
		Path vault = Files.createDirectories(tmp.resolve("vault"));
		Files.writeString(vault.resolve("vault.cryptomator"), "x");
		Files.createDirectories(vault.resolve("d"));
		Files.writeString(vault.resolve("d").resolve("dirid.c9r"), "x");
		Path outside = Files.createDirectories(tmp.resolve("outside"));
		Files.writeString(outside.resolve("secret.c9r"), "x");
		return vault;
	}

	private static void junction(Path link, Path target) throws Exception {
		Process p = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).redirectErrorStream(true).start();
		Assumptions.assumeTrue(p.waitFor() == 0, "mklink /J not available");
	}

	@Test
	void junctionToOutsideIsLinkAndNotDescended() throws Exception {
		Assumptions.assumeTrue(SystemUtils.IS_OS_WINDOWS);
		Path vault = newVaultWithOutside();
		junction(vault.resolve("jct"), tmp.resolve("outside"));

		VaultTree tree = new VaultTreeScanner(new FakeCloudFiles()).scan(vault, Set.of());

		VaultEntry jct = find(tree, "jct");
		Assertions.assertNotNull(jct);
		Assertions.assertTrue(jct.isLink());
		Assertions.assertFalse(jct.insideVault());
		Assertions.assertNull(find(tree, "jct\\secret.c9r"), "must not descend into a junction");
		Assertions.assertFalse(find(tree, "vault.cryptomator").isLink());
	}

	@Test
	void symlinkToOutsideIsLinkAndNotDescended() throws Exception {
		Path vault = newVaultWithOutside();
		try {
			Files.createSymbolicLink(vault.resolve("lnk"), tmp.resolve("outside"));
			Files.createSymbolicLink(vault.resolve("flnk.c9r"), tmp.resolve("outside").resolve("secret.c9r"));
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("symbolic links not permitted: " + e);
		}

		VaultTree tree = new VaultTreeScanner(new FakeCloudFiles()).scan(vault, Set.of());

		Assertions.assertTrue(find(tree, "lnk").isLink());
		Assertions.assertFalse(find(tree, "lnk").insideVault());
		Assertions.assertNull(find(tree, "lnk\\secret.c9r"));
		Assertions.assertTrue(find(tree, "flnk.c9r").isLink());
		Assertions.assertFalse(find(tree, "flnk.c9r").insideVault());
	}

	@Test
	void junctionInsideVaultIsStillLink() throws Exception {
		Assumptions.assumeTrue(SystemUtils.IS_OS_WINDOWS);
		Path vault = newVaultWithOutside();
		junction(vault.resolve("alias"), vault.resolve("d"));

		VaultTree tree = new VaultTreeScanner(new FakeCloudFiles()).scan(vault, Set.of());

		Assertions.assertTrue(find(tree, "alias").isLink(), "a junction is never pinned, even inside the vault");
		Assertions.assertNull(find(tree, "alias\\dirid.c9r"));
	}
}
