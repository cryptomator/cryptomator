package org.cryptomator.ipc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public class ServerTest {

	private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);

	private final Semaphore revealed = new Semaphore(0);
	private final IpcMessageListener listener = new IpcMessageListener() {
		@Override
		public void revealRunningApp() {
			revealed.release();
		}

		@Override
		public void handleLaunchArgs(List<String> args) {
		}
	};

	private ExecutorService executor;
	private Path socketPath;
	private Server server;

	@BeforeEach
	public void setup(@TempDir Path tmpDir) throws IOException {
		executor = Executors.newSingleThreadExecutor();
		socketPath = tmpDir.resolve("server.sock");
		server = Server.create(socketPath, READ_TIMEOUT);
		server.listen(listener, executor);
	}

	@AfterEach
	public void teardown() throws IOException {
		server.close();
		executor.shutdownNow();
	}

	@ParameterizedTest(name = "length {0}")
	@ValueSource(ints = {-1, Integer.MIN_VALUE, IpcMessage.MAX_PAYLOAD_LENGTH + 1, Integer.MAX_VALUE})
	@Timeout(10)
	public void testInvalidLengthDoesNotStopServer(int length) throws IOException, InterruptedException {
		try (var bad = connect()) {
			sendHeader(bad, IpcMessage.MessageType.REVEAL_RUNNING_APP.ordinal(), length);
			Assertions.assertEquals(-1, bad.read(ByteBuffer.allocate(1)), "connection with invalid header should be closed");
		}

		assertRevealDelivered(READ_TIMEOUT);
	}

	@Test
	@Timeout(10)
	public void testUnknownMessageTypeDoesNotStopServer() throws IOException, InterruptedException {
		try (var bad = connect()) {
			sendHeader(bad, 42, 0);
			Assertions.assertEquals(-1, bad.read(ByteBuffer.allocate(1)), "connection with invalid header should be closed");
		}

		assertRevealDelivered(READ_TIMEOUT);
	}

	@Test
	public void testIdleClientDoesNotBlockOtherClients() throws IOException, InterruptedException {
		try (var idle = connect()) {
			sendHeader(idle, IpcMessage.MessageType.HANDLE_LAUNCH_ARGS.ordinal(), 100); // incomplete message, then idle
			assertRevealDelivered(Duration.ofSeconds(1)); // before the read timeout closes the idle connection
		}
	}

	@Test
	@Timeout(10)
	public void testIdleClientIsDisconnectedAfterTimeout() throws IOException {
		try (var idle = connect()) {
			var start = System.nanoTime();
			Assertions.assertEquals(-1, idle.read(ByteBuffer.allocate(1)));
			Assertions.assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5));
		}
	}

	@Test
	public void testSeveralMessagesOnOneConnection() throws IOException, InterruptedException {
		try (var ch = connect()) {
			new RevealRunningAppMessage().send(ch);
			new RevealRunningAppMessage().send(ch);
			Assertions.assertTrue(revealed.tryAcquire(2, 2, TimeUnit.SECONDS));
		}
	}

	private SocketChannel connect() throws IOException {
		return SocketChannel.open(UnixDomainSocketAddress.of(socketPath));
	}

	private static void sendHeader(SocketChannel ch, int type, int length) throws IOException {
		var header = ByteBuffer.allocate(2 * Integer.BYTES).putInt(type).putInt(length).flip();
		while (header.hasRemaining()) {
			ch.write(header);
		}
	}

	private void assertRevealDelivered(Duration timeout) throws IOException, InterruptedException {
		try (var good = connect()) {
			new RevealRunningAppMessage().send(good);
			Assertions.assertTrue(revealed.tryAcquire(timeout.toMillis(), TimeUnit.MILLISECONDS), "valid message was not delivered");
		}
	}

}
