package org.cryptomator.ui.keyloading.masterkeyfile;

import org.cryptomator.common.UnsupportedScryptParametersException;
import org.cryptomator.common.cloud.CloudErrorClassifier;
import org.cryptomator.common.cloud.FakeCloudFiles;
import org.cryptomator.common.cloud.UnlockFailureKind;
import org.cryptomator.common.keychain.KeychainManager;
import org.cryptomator.common.vaults.Vault;
import org.cryptomator.cryptolib.api.Masterkey;
import org.cryptomator.cryptolib.api.MasterkeyLoadingFailedException;
import org.cryptomator.cryptolib.common.MasterkeyFileAccess;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import javafx.stage.Stage;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ListResourceBundle;
import java.util.Optional;

class MasterkeyFileLoadingStrategyTest {

	private static final URI KEY_ID = URI.create("masterkeyfile:masterkey.cryptomator");

	@TempDir
	Path vaultDir;

	private final MasterkeyFileAccess masterkeyFileAccess = new MasterkeyFileAccess(new byte[0], new SecureRandom());
	private Path masterkeyFile;
	private MasterkeyFileLoadingStrategy strategy;

	@BeforeEach
	void setup() {
		masterkeyFile = vaultDir.resolve("masterkey.cryptomator");
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.getPath()).thenReturn(vaultDir);
		var resourceBundle = new ListResourceBundle() {
			@Override
			protected Object[][] getContents() {
				return new Object[][]{{"unlock.title", "Unlock %s"}};
			}
		};
		strategy = new MasterkeyFileLoadingStrategy(vault, masterkeyFileAccess, Mockito.mock(Stage.class), Optional.of("pass".toCharArray()), Mockito.mock(PassphraseEntryComponent.Builder.class), Mockito.mock(ChooseMasterkeyFileComponent.Builder.class), Mockito.mock(KeychainManager.class), resourceBundle);
	}

	@Test
	void testUnsupportedScryptParametersRemainDirectCause() throws IOException {
		masterkeyFileAccess.persist(Masterkey.generate(new SecureRandom()), masterkeyFile, "pass");
		var content = Files.readString(masterkeyFile, StandardCharsets.UTF_8);
		Files.writeString(masterkeyFile, content.replaceFirst("\"scryptCostParam\":\\s*\\d+", "\"scryptCostParam\": 1048576"), StandardCharsets.UTF_8);

		var e = Assertions.assertThrows(MasterkeyLoadingFailedException.class, () -> strategy.loadKey(KEY_ID));

		// UnlockWorkflow shows the "Unsupported vault" dialog only for this exact shape
		Assertions.assertInstanceOf(UnsupportedScryptParametersException.class, e.getCause());
	}

	@Test
	void testCorruptOnlineOnlyMasterkeyIsNotCloudFileUnavailable() throws IOException {
		Files.writeString(masterkeyFile, "{ corrupt", StandardCharsets.UTF_8);
		var cloud = new FakeCloudFiles();
		cloud.setAttributes(masterkeyFile, FakeCloudFiles.RECALL_ON_DATA_ACCESS);

		var e = Assertions.assertThrows(MasterkeyLoadingFailedException.class, () -> strategy.loadKey(KEY_ID));

		var criticalFiles = CloudErrorClassifier.criticalFiles(vaultDir, KEY_ID);
		Assertions.assertEquals(UnlockFailureKind.OTHER, CloudErrorClassifier.classify(e, criticalFiles, cloud));
	}
}
