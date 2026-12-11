package org.cryptomator.common.cloud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

// LOCAL-NTFS: real Win32 calls on plain files in a JUnit temp dir outside any sync root. No cloud storage client, no provider verification.
@EnabledOnOs(OS.WINDOWS)
class WindowsCloudFilesTest {

	@TempDir
	Path tmp;

	private final WindowsCloudFiles cloudFiles = new WindowsCloudFiles();

	@BeforeEach
	void setup() {
		Assumptions.assumeFalse(cloudFiles.supportsPinning(tmp), "temp dir is inside a sync root, not touching it");
	}

	private int dosAttributes(Path file) throws IOException {
		return (Integer) Files.getAttribute(file, "dos:attributes", LinkOption.NOFOLLOW_LINKS);
	}

	@Test
	void testSetPinStateChangesOnlyThePinBits() throws IOException {
		var file = Files.writeString(tmp.resolve("dir.c9r"), "x");
		Files.setAttribute(file, "dos:hidden", true);
		int before = dosAttributes(file);

		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.DEFAULT, PinState.PINNED));
		Assertions.assertEquals(PinState.PINNED, cloudFiles.pinStateOf(file));
		Assertions.assertEquals(before | AttributeMapping.PINNED, dosAttributes(file));

		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.PINNED, PinState.UNPINNED));
		Assertions.assertEquals(PinState.UNPINNED, cloudFiles.pinStateOf(file));
		Assertions.assertEquals(before | AttributeMapping.UNPINNED, dosAttributes(file));

		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.UNPINNED, PinState.DEFAULT));
		Assertions.assertEquals(PinState.DEFAULT, cloudFiles.pinStateOf(file));
		Assertions.assertEquals(before, dosAttributes(file));
		Assertions.assertEquals("x", Files.readString(file));
	}

	@Test
	void testSetPinStateWritesNothingIfTheCurrentStateIsNotTheExpectedOne() throws IOException {
		var file = Files.writeString(tmp.resolve("dirid.c9r"), "x");
		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.DEFAULT, PinState.UNPINNED));
		int before = dosAttributes(file);

		Assertions.assertFalse(cloudFiles.setPinState(file, PinState.DEFAULT, PinState.PINNED));
		Assertions.assertFalse(cloudFiles.setPinState(file, PinState.PINNED, PinState.DEFAULT));
		Assertions.assertEquals(before, dosAttributes(file));
		Assertions.assertEquals(PinState.UNPINNED, cloudFiles.pinStateOf(file));
	}

	@Test
	void testLongPath() throws IOException {
		var dir = Files.createDirectories(tmp.resolve("d").resolve("A".repeat(120)).resolve("B".repeat(120)));
		var file = Files.writeString(dir.resolve("name.c9s"), "x");
		Assumptions.assumeTrue(file.toAbsolutePath().toString().length() > 260);

		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.DEFAULT, PinState.PINNED));
		Assertions.assertEquals(PinState.PINNED, cloudFiles.pinStateOf(file));
		Assertions.assertTrue(cloudFiles.setPinState(file, PinState.PINNED, PinState.DEFAULT));
		Assertions.assertEquals(PinState.DEFAULT, cloudFiles.pinStateOf(file));
	}

	@Test
	void testMissingFile() {
		var missing = tmp.resolve("missing.c9r");

		Assertions.assertThrows(IOException.class, () -> cloudFiles.pinStateOf(missing));
		Assertions.assertThrows(IOException.class, () -> cloudFiles.setPinState(missing, PinState.DEFAULT, PinState.PINNED));
		Assertions.assertFalse(Files.exists(missing));
	}
}
