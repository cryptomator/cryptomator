package org.cryptomator.ipc;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class IpcCommunicatorTest {

	@Test
	public void testSendAndReceive(@TempDir Path tmpDir) throws IOException, InterruptedException {
		var socketPath = tmpDir.resolve("foo.sock");
		try (var server = IpcCommunicator.create(List.of(socketPath));
			 var client = IpcCommunicator.create(List.of(socketPath))) {
			Assertions.assertNotSame(server, client);

			var cdl = new CountDownLatch(1);
			var executor = Executors.newSingleThreadExecutor();
			server.listen(new IpcMessageListener() {
				@Override
				public void revealRunningApp() {
					cdl.countDown();
				}

				@Override
				public void handleLaunchArgs(List<String> args) {

				}
			}, executor);
			client.sendRevealRunningApp();

			Assertions.assertTimeoutPreemptively(Duration.ofMillis(300), (Executable) cdl::await);
			executor.shutdown();
		}
	}

	@Test
	public void testStaleSocketFileIsReplaced(@TempDir Path tmpDir) throws IOException {
		var socketPath = tmpDir.resolve("foo.sock");
		Files.writeString(socketPath, "stale");
		try (var communicator = IpcCommunicator.create(List.of(socketPath))) {
			Assertions.assertInstanceOf(Server.class, communicator);
		}
	}

	@Test
	public void testBindingFailsIfServerIsRunning(@TempDir Path tmpDir) throws IOException {
		var socketPath = tmpDir.resolve("foo.sock");
		try (var server = Server.create(socketPath)) {
			Assertions.assertThrows(IOException.class, () -> Server.create(socketPath));
		}
	}

	@Test
	public void testConcurrentCreateYieldsSingleServer(@TempDir Path tmpDir) throws Exception {
		var executor = Executors.newFixedThreadPool(2);
		try {
			for (int i = 0; i < 20; i++) {
				var socketPath = tmpDir.resolve("race" + i + ".sock");
				var barrier = new CyclicBarrier(2);
				Callable<IpcCommunicator> task = () -> {
					barrier.await();
					return IpcCommunicator.create(List.of(socketPath));
				};
				var f1 = executor.submit(task);
				var f2 = executor.submit(task);
				try (var c1 = f1.get(5, TimeUnit.SECONDS); var c2 = f2.get(5, TimeUnit.SECONDS)) {
					Assertions.assertNotEquals(c1.isClient(), c2.isClient(), "round " + i + ": expected one server and one client, got " + c1.getClass().getSimpleName() + " and " + c2.getClass().getSimpleName());
				}
			}
		} finally {
			executor.shutdownNow();
		}
	}

}