package org.cryptomator.common.cloud;

import org.cryptomator.common.Constants;
import org.cryptomator.cryptofs.VaultConfigLoadException;
import org.cryptomator.cryptolib.api.InvalidPassphraseException;
import org.cryptomator.ui.keyloading.masterkeyfile.MasterkeyFileLoadingStrategy;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.CharacterCodingException;
import java.nio.file.FileSystemException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Decides whether a failure was caused by a critical vault file that could not be read while its attributes indicate it may not be fully local.
 * <p>
 * The failed file is identified by a {@link FileSystemException} naming it. Read sites whose I/O errors carry no file name wrap them with {@link #withFileContext(Path, IOException)}.
 */
public final class CloudErrorClassifier {

	private CloudErrorClassifier() {}

	/**
	 * Determines the critical files of a vault: the vault config always, the masterkey file only if the key id of the vault config uses the masterkey file scheme and points to a file inside the vault (Hub vaults have none).
	 *
	 * @param vaultPath path of the vault directory
	 * @param keyId key id of the vault config, may be null if unknown
	 * @return the critical files
	 */
	public static List<Path> criticalFiles(Path vaultPath, URI keyId) {
		var vaultConfig = vaultPath.resolve(Constants.VAULTCONFIG_FILENAME);
		return masterkeyFileInVault(vaultPath, keyId).map(masterkeyFile -> List.of(vaultConfig, masterkeyFile)).orElse(List.of(vaultConfig));
	}

	private static Optional<Path> masterkeyFileInVault(Path vaultPath, URI keyId) {
		if (keyId == null || !MasterkeyFileLoadingStrategy.SCHEME.equalsIgnoreCase(keyId.getScheme()) || keyId.getSchemeSpecificPart() == null) {
			return Optional.empty();
		}
		try {
			var vaultDir = vaultPath.toAbsolutePath().normalize();
			var masterkeyFile = vaultPath.resolve(keyId.getSchemeSpecificPart()).normalize();
			var absoluteMasterkeyFile = masterkeyFile.toAbsolutePath().normalize();
			return absoluteMasterkeyFile.startsWith(vaultDir) && !absoluteMasterkeyFile.equals(vaultDir) ? Optional.of(masterkeyFile) : Optional.empty();
		} catch (InvalidPathException e) {
			return Optional.empty();
		}
	}

	/**
	 * Attaches the file to an I/O error of reading it, so that {@link #classify} can identify the failed file.
	 *
	 * @param file the file that was read
	 * @param e the error of reading it
	 * @return {@code e} itself if it already is a {@link FileSystemException} or a decoding error of the content, otherwise a {@link FileSystemException} for {@code file} caused by {@code e}
	 */
	public static IOException withFileContext(Path file, IOException e) {
		if (e instanceof FileSystemException || e instanceof CharacterCodingException) {
			return e;
		}
		var withFile = new FileSystemException(file.toString(), null, e.getMessage());
		withFile.initCause(e);
		return withFile;
	}

	/**
	 * Decides whether a failure is caused by a critical vault file that could not be read while it is online-only.
	 * Each critical file is judged on its own: only the file named by the failure counts, its state alone decides.
	 *
	 * @param failure The failure, possibly with a cause chain
	 * @param criticalFiles The critical vault files
	 * @param detector Provides the availability of a file
	 * @return {@link UnlockFailureKind#CLOUD_FILE_UNAVAILABLE} if the failure, or one of its causes, is a {@link FileSystemException} for a critical file whose state is {@link AvailabilityState#ONLINE_ONLY}, unless the failure is an invalid passphrase or a vault config parse error; otherwise {@link UnlockFailureKind#OTHER}
	 */
	public static UnlockFailureKind classify(Throwable failure, Collection<Path> criticalFiles, PlaceholderDetector detector) {
		boolean onlineOnlyFileFailed = false;
		Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Throwable t = failure; t != null && visited.add(t); t = t.getCause()) {
			if (t instanceof InvalidPassphraseException || t instanceof VaultConfigLoadException) {
				return UnlockFailureKind.OTHER;
			}
			if (t instanceof FileSystemException e && e.getFile() != null) {
				onlineOnlyFileFailed |= criticalFiles.stream().anyMatch(f -> isSameFile(f, e.getFile()) && detector.availabilityOf(f) == AvailabilityState.ONLINE_ONLY);
			}
		}
		return onlineOnlyFileFailed ? UnlockFailureKind.CLOUD_FILE_UNAVAILABLE : UnlockFailureKind.OTHER;
	}

	private static boolean isSameFile(Path criticalFile, String reportedFile) {
		try {
			return criticalFile.toAbsolutePath().normalize().equals(Path.of(reportedFile).toAbsolutePath().normalize());
		} catch (InvalidPathException e) {
			return false;
		}
	}
}
