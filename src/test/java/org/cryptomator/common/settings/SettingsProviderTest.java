package org.cryptomator.common.settings;

import org.cryptomator.common.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Stream;

public class SettingsProviderTest {

	@TempDir
	Path tmpDir;

	private Path settingsPath;
	private Environment env;
	private ScheduledExecutorService scheduler;

	@BeforeEach
	public void setup() {
		settingsPath = tmpDir.resolve("sub").resolve("settings.json");
		env = Mockito.mock(Environment.class);
		Mockito.when(env.getSettingsPath()).thenAnswer(_ -> Stream.of(settingsPath));
		Mockito.when(env.getAppVersionWithBuildNumber()).thenReturn("1.2.3");
		scheduler = Executors.newSingleThreadScheduledExecutor();
	}

	@AfterEach
	public void tearDown() {
		scheduler.shutdownNow();
	}

	@Test
	public void testSaveNowWritesSettingsFileWithoutLeavingTmpFile() throws IOException {
		var provider = new SettingsProvider(env, scheduler);
		var settings = provider.get();
		settings.port.set(42428);

		provider.saveNow(settings);

		Assertions.assertTrue(Files.isRegularFile(settingsPath));
		Assertions.assertFalse(Files.exists(settingsPath.resolveSibling("settings.json.tmp")));
		var json = Files.readString(settingsPath, StandardCharsets.UTF_8);
		Assertions.assertTrue(json.contains("42428"));
		Assertions.assertTrue(json.contains("1.2.3"));
	}

	@Test
	public void testSaveNowReplacesLongerExistingFileAndCanBeReloaded() throws IOException {
		Files.createDirectories(settingsPath.getParent());
		Files.writeString(settingsPath, "{\"port\": 1}" + " ".repeat(10_000), StandardCharsets.UTF_8);
		var provider = new SettingsProvider(env, scheduler);
		var settings = provider.get();
		settings.port.set(42429);

		provider.saveNow(settings);

		var reloaded = new SettingsProvider(env, scheduler).get();
		Assertions.assertEquals(42429, reloaded.port.get());
		Assertions.assertTrue(Files.size(settingsPath) < 10_000);
	}

}
