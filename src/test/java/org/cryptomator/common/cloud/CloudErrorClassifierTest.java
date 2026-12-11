package org.cryptomator.common.cloud;

import org.cryptomator.cryptofs.VaultConfigLoadException;
import org.cryptomator.cryptolib.api.InvalidPassphraseException;
import org.cryptomator.cryptolib.api.MasterkeyLoadingFailedException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.List;

class CloudErrorClassifierTest {

	private final Path vault = Path.of("vault").toAbsolutePath();
	private final Path config = vault.resolve("vault.cryptomator");
	private final Path masterkey = vault.resolve("masterkey.cryptomator");
	private final FakeCloudFiles cloud = new FakeCloudFiles();
	private final List<Path> critical = List.of(config, masterkey);

	private UnlockFailureKind classify(Throwable failure) {
		return CloudErrorClassifier.classify(failure, critical, cloud);
	}

	@Test
	void testFailedOnlineOnlyFileIsCloudFileUnavailable() {
		cloud.setAttributes(masterkey, FakeCloudFiles.OFFLINE);
		var failure = new MasterkeyLoadingFailedException("offline", new FileSystemException(masterkey.toString()));
		Assertions.assertEquals(UnlockFailureKind.CLOUD_FILE_UNAVAILABLE, classify(failure));
	}

	@Test
	void testReadErrorWithoutFileNameIsAttributedByReadSite() {
		cloud.setAttributes(config, FakeCloudFiles.RECALL_ON_DATA_ACCESS);
		var readError = new IOException("cloud provider unavailable");
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(readError));
		Assertions.assertEquals(UnlockFailureKind.CLOUD_FILE_UNAVAILABLE, classify(CloudErrorClassifier.withFileContext(config, readError)));
	}

	@Test
	void testFailedLocalFileIsDecidedByItsOwnStateNotByTheOtherFile() {
		cloud.setAttributes(config, FakeCloudFiles.RECALL_ON_OPEN);
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new FileSystemException(masterkey.toString())));
		Assertions.assertEquals(UnlockFailureKind.CLOUD_FILE_UNAVAILABLE, classify(new FileSystemException(config.toString())));
	}

	@Test
	void testUnreadableAttributesAreNotCloud() {
		cloud.makeUnreadable(config);
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new FileSystemException(config.toString())));
	}

	@Test
	void testWrongPasswordIsNotCloud() {
		cloud.setAttributes(masterkey, FakeCloudFiles.OFFLINE);
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new InvalidPassphraseException()));
	}

	@Test
	void testCorruptLocalFileIsNotCloud() {
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new VaultConfigLoadException("corrupt")));
	}

	@Test
	void testFailureOfOtherFileIsNotCloud() {
		cloud.setAttributes(config, FakeCloudFiles.OFFLINE);
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new IOException("mount failed")));
		Assertions.assertEquals(UnlockFailureKind.OTHER, classify(new FileSystemException(vault.resolve("d").toString())));
	}

	@Test
	void testUnsupportedPlatformIsNotCloud() {
		Assertions.assertEquals(UnlockFailureKind.OTHER, CloudErrorClassifier.classify(new FileSystemException(config.toString()), critical, new UnsupportedCloudFiles()));
	}

	@Test
	void testMasterkeyIsCriticalOnlyIfKeyIdPointsToMasterkeyFileInsideVault() {
		Assertions.assertEquals(List.of(config, masterkey), CloudErrorClassifier.criticalFiles(vault, URI.create("masterkeyfile:masterkey.cryptomator")));
		Assertions.assertEquals(List.of(config), CloudErrorClassifier.criticalFiles(vault, URI.create("masterkeyfile:../masterkey.cryptomator")));
		Assertions.assertEquals(List.of(config), CloudErrorClassifier.criticalFiles(vault, URI.create("hub+https://hub.example.com/api/vaults/123")));
		Assertions.assertEquals(List.of(config), CloudErrorClassifier.criticalFiles(vault, null));
	}
}
