package org.cryptomator.common.cloud;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Walks a vault directory and collects metadata only. Never opens file content and never follows links.
 * <p>
 * Entries that are symbolic links or whose real path differs from the expected path below the real vault root
 * (junctions) are marked as links and are not descended into. Entries that are "other" but resolve to their expected
 * path (e.g. cloud placeholder reparse points) are treated as regular files.
 * Entries that cannot be visited (attributes not readable, directory not listable) are listed in {@link VaultTree#failed()},
 * because a directory that cannot be listed may hide structure files; the scan continues. Entries removed during the scan are left out.
 */
final class VaultTreeScanner {

	private final PlaceholderDetector detector;

	VaultTreeScanner(PlaceholderDetector detector) {
		this.detector = detector;
	}

	/**
	 * @param vaultRoot The vault directory
	 * @param keyFiles Key files named by the vault config, relative to the vault root, see {@link VaultFileClassifier#classify(Path, boolean, Set)}
	 * @return A snapshot of the vault directory
	 * @throws IOException If the vault root itself cannot be resolved or listed
	 */
	VaultTree scan(Path vaultRoot, Set<Path> keyFiles) throws IOException {
		Path realRoot = vaultRoot.toRealPath();
		List<VaultEntry> entries = new ArrayList<>();
		List<Path> failed = new ArrayList<>();
		Files.walkFileTree(vaultRoot, EnumSet.noneOf(FileVisitOption.class), Integer.MAX_VALUE, new SimpleFileVisitor<>() {

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
				Path relative = vaultRoot.relativize(file);
				boolean isLink = attrs.isSymbolicLink();
				boolean inside = true;
				if (isLink || attrs.isOther()) {
					Path real = realPathOrNull(file);
					inside = real != null && real.startsWith(realRoot);
					isLink = isLink || real == null || !real.equals(realRoot.resolve(relative.toString()));
				}
				VaultFileKind kind = VaultFileClassifier.classify(relative, attrs.isDirectory(), keyFiles);
				entries.add(new VaultEntry(relative, kind, attrs.size(), detector.availabilityOf(file), isLink, inside));
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
				if (dir.equals(vaultRoot)) {
					return FileVisitResult.CONTINUE;
				}
				Path relative = vaultRoot.relativize(dir);
				Path real = realPathOrNull(dir);
				if (real != null && real.equals(realRoot.resolve(relative.toString()))) {
					entries.add(new VaultEntry(relative, VaultFileKind.OTHER, attrs.size(), detector.availabilityOf(dir), false, true));
					return FileVisitResult.CONTINUE;
				}
				entries.add(new VaultEntry(relative, VaultFileKind.OTHER, attrs.size(), detector.availabilityOf(dir), true, real != null && real.startsWith(realRoot)));
				return FileVisitResult.SKIP_SUBTREE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
				if (file.equals(vaultRoot)) {
					throw exc;
				} else if (!(exc instanceof NoSuchFileException)) {
					failed.add(vaultRoot.relativize(file));
				}
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
				if (exc != null && dir.equals(vaultRoot)) {
					throw exc;
				} else if (exc != null) {
					failed.add(vaultRoot.relativize(dir));
				}
				return FileVisitResult.CONTINUE;
			}
		});
		return new VaultTree(vaultRoot, List.copyOf(entries), List.copyOf(failed));
	}

	private static Path realPathOrNull(Path path) {
		try {
			return path.toRealPath();
		} catch (IOException e) {
			return null;
		}
	}
}
