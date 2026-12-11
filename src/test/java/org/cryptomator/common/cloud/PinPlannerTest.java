package org.cryptomator.common.cloud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

// FAKE-TEST: in-memory vault trees, no file system access
class PinPlannerTest {

	private static final Path MASTERKEY = Path.of("masterkey.cryptomator");

	private static VaultEntry entry(String path, boolean isLink, boolean inside, Set<Path> keyFiles) {
		var relative = Path.of(path);
		return new VaultEntry(relative, VaultFileClassifier.classify(relative, false, keyFiles), 1, AvailabilityState.LOCAL, isLink, inside);
	}

	private static List<Path> plan(VaultEntry... entries) {
		return PinPlanner.plan(new VaultTree(Path.of("vault"), List.of(entries))).stream().map(VaultEntry::relativePath).toList();
	}

	@Test
	void testLinksAndEntriesOutsideTheVaultAreNotPlanned() {
		var planned = plan( //
				entry("vault.cryptomator", false, true, Set.of()), //
				entry("d/AB/CDEF/dirid.c9r", false, true, Set.of()), //
				entry("d/AB/CDEF/out.c9r/dir.c9r", true, false, Set.of()), // link to outside the vault
				entry("d/AB/CDEF/in.c9r/dir.c9r", true, true, Set.of()), // link inside the vault
				entry("d/AB/CDEF/other.c9r/dir.c9r", false, false, Set.of())); // real path outside the vault

		Assertions.assertEquals(List.of(Path.of("vault.cryptomator"), Path.of("d/AB/CDEF/dirid.c9r")), planned);
	}

	@Test
	void testStructureFilesArePlannedButContentNever() {
		var planned = plan( //
				entry("d/AB/CDEF/a.c9r/dir.c9r", false, true, Set.of()), //
				entry("d/AB/CDEF/b.c9s/name.c9s", false, true, Set.of()), //
				entry("d/AB/CDEF/c.c9r/symlink.c9r", false, true, Set.of()), //
				entry("d/AB/CDEF/b.c9s/contents.c9r", false, true, Set.of()), //
				entry("d/AB/CDEF/file.c9r", false, true, Set.of()), //
				entry("d/AB/CDEF/file.c9r", false, true, Set.of(Path.of("d/AB/CDEF/file.c9r"))), // a key id pointing to a content file does not make it critical
				entry("vault.cryptomator.bkup", false, true, Set.of()), //
				entry("IMPORTANT.rtf", false, true, Set.of()));

		Assertions.assertEquals(List.of(Path.of("d/AB/CDEF/a.c9r/dir.c9r"), Path.of("d/AB/CDEF/b.c9s/name.c9s"), Path.of("d/AB/CDEF/c.c9r/symlink.c9r")), planned);
	}

	@Test
	void testMasterkeyIsPlannedOnlyIfNamedByTheKeyId() {
		Assertions.assertEquals(List.of(MASTERKEY), plan(entry("masterkey.cryptomator", false, true, Set.of(MASTERKEY))));
		Assertions.assertEquals(List.of(), plan(entry("masterkey.cryptomator", false, true, Set.of())), "Hub vault: no masterkey file");
	}
}
