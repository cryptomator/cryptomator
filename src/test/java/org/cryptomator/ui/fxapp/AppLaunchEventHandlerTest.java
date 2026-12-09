package org.cryptomator.ui.fxapp;

import org.cryptomator.common.vaults.VaultListManager;
import org.cryptomator.launcher.AppLaunchEvent;
import org.cryptomator.ui.common.VaultService;
import org.cryptomator.ui.dialogs.Dialogs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import javafx.stage.Stage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;

class AppLaunchEventHandlerTest {

	private final BlockingQueue<AppLaunchEvent> queue = new LinkedBlockingQueue<>();
	private final ExecutorService executor = Executors.newSingleThreadExecutor();
	private final VaultListManager vaultListManager = Mockito.mock(VaultListManager.class);
	private final AppLaunchEventHandler handler = new AppLaunchEventHandler(queue, executor, Mockito.mock(FxApplicationWindows.class), vaultListManager, Mockito.mock(VaultService.class), Mockito.mock(Stage.class), Mockito.mock(Dialogs.class));

	@AfterEach
	public void tearDown() {
		executor.shutdownNow();
	}

	@Test
	public void testRootPathDoesNotStopHandlingLaunchEvents(@TempDir Path tmpDir) throws IOException {
		Path root = tmpDir.toRealPath().getRoot();
		Path vaultDir = Files.createDirectory(tmpDir.resolve("vault"));
		Mockito.when(vaultListManager.get(Mockito.any())).thenReturn(Optional.empty());

		handler.startHandlingLaunchEvents();
		queue.add(new AppLaunchEvent(AppLaunchEvent.EventType.OPEN_FILE, List.of(root)));
		queue.add(new AppLaunchEvent(AppLaunchEvent.EventType.OPEN_FILE, List.of(vaultDir)));

		Mockito.verify(vaultListManager, Mockito.timeout(5000)).add(root);
		Mockito.verify(vaultListManager, Mockito.timeout(5000)).add(vaultDir);
	}

	@Test
	public void testVaultConfigPathOpensParentDirectory(@TempDir Path tmpDir) throws IOException {
		Path vaultDir = Files.createDirectory(tmpDir.resolve("vault"));
		Path vaultConfig = vaultDir.resolve("vault.cryptomator");
		Mockito.when(vaultListManager.get(Mockito.any())).thenReturn(Optional.empty());

		handler.startHandlingLaunchEvents();
		queue.add(new AppLaunchEvent(AppLaunchEvent.EventType.OPEN_FILE, List.of(vaultConfig)));

		Mockito.verify(vaultListManager, Mockito.timeout(5000)).add(vaultDir);
	}

}
