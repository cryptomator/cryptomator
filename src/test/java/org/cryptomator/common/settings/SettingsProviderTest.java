package org.cryptomator.common.settings;

import org.cryptomator.common.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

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
		Mockito.doAnswer(_ -> Stream.of(settingsPath)).when(env).getSettingsPath();
		Mockito.doReturn("1.2.3").when(env).getAppVersionWithBuildNumber();
		scheduler = Executors.newSingleThreadScheduledExecutor();
	}

	@AfterEach
	public void tearDown() {
		scheduler.shutdownNow();
	}

	@Test
	public void testSaveNowWritesSettingsThatCanBeReloaded() {
		var provider = new SettingsProvider(env, scheduler);
		var settings = provider.get();
		settings.port.set(42428);

		provider.saveNow(settings);

		Assertions.assertFalse(Files.exists(settingsPath.resolveSibling("settings.json.tmp")));
		var reloaded = new SettingsProvider(env, scheduler).get();
		Assertions.assertEquals(42428, reloaded.port.get());
	}

	@Test
	public void testSaveNowReplacesExistingSettingsCleanly() {
		var provider = new SettingsProvider(env, scheduler);
		var settings = provider.get();
		settings.port.set(42428);
		provider.saveNow(settings);

		settings.port.set(42429);
		provider.saveNow(settings);

		Assertions.assertFalse(Files.exists(settingsPath.resolveSibling("settings.json.tmp")));
		var reloaded = new SettingsProvider(env, scheduler).get();
		Assertions.assertEquals(42429, reloaded.port.get());
	}

}
