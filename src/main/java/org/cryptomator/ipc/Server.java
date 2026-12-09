package org.cryptomator.ipc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.EOFException;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.AlreadyBoundException;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.UnsupportedAddressTypeException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

class Server implements IpcCommunicator {

	private static final Logger LOG = LoggerFactory.getLogger(Server.class);
	private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(10);

	private final ServerSocketChannel serverSocketChannel;
	private final Path socketPath;
	private final Duration readTimeout;
	private final Set<SocketChannel> connections = ConcurrentHashMap.newKeySet();
	private final ScheduledExecutorService readTimeoutScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		var t = new Thread(r, "IPC-read-timeout");
		t.setDaemon(true);
		return t;
	});

	private Server(ServerSocketChannel serverSocketChannel, Path socketPath, Duration readTimeout) {
		this.serverSocketChannel = serverSocketChannel;
		this.socketPath = socketPath;
		this.readTimeout = readTimeout;
	}

	public static Server create(Path socketPath) throws IOException {
		return create(socketPath, DEFAULT_READ_TIMEOUT);
	}

	static Server create(Path socketPath, Duration readTimeout) throws IOException {
		Files.createDirectories(socketPath.getParent());
		var address = UnixDomainSocketAddress.of(socketPath);
		ServerSocketChannel ch = null;
		try {
			ch = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
			ch.bind(address);
			LOG.info("Spawning IPC server listening on socket {}", socketPath);
			return new Server(ch, socketPath, readTimeout);
		} catch (IOException | AlreadyBoundException | UnsupportedAddressTypeException e) {
			if (ch != null) {
				ch.close();
			}
			throw e;
		}
	}

	@Override
	public boolean isClient() {
		return false;
	}

	@Override
	public void listen(IpcMessageListener listener, Executor executor) {
		executor.execute(() -> {
			int errorCount = 0;
			while (serverSocketChannel.isOpen()) {
				try {
					var ch = serverSocketChannel.accept();
					handleConnectionInBackground(ch, listener);
					errorCount = 0;
				} catch (AsynchronousCloseException e) {
					LOG.info("Closing server socket due to closed channel.");
					return; // serverSocketChannel closed or listener interrupted
				} catch (ClosedChannelException e) {
					// serverSocketChannel closed, loop ends
				} catch (IOException e) {
					errorCount++;
					LOG.error("Failed to accept IPC connection", e);
					if(errorCount > 100) { //apparently something is broken, prevent log spam
						LOG.info("Closing server socket due to too many failed requests.");
						return;
					}
				}
			}
		});
	}

	/**
	 * Reads messages from the given connection on its own thread, so that a slow or idle client cannot block other clients.
	 */
	private void handleConnectionInBackground(SocketChannel ch, IpcMessageListener listener) {
		connections.add(ch);
		var thread = new Thread(() -> handleConnection(ch, listener), "IPC-connection");
		thread.setDaemon(true);
		thread.start();
	}

	private void handleConnection(SocketChannel ch, IpcMessageListener listener) {
		try (ch) {
			while (ch.isOpen()) {
				// blocking channel reads have no timeout, so close the connection if a message is not complete in time
				var timeout = readTimeoutScheduler.schedule(() -> closeQuietly(ch), readTimeout.toMillis(), TimeUnit.MILLISECONDS);
				IpcMessage msg;
				try {
					msg = IpcMessage.receive(ch);
				} finally {
					timeout.cancel(false);
				}
				synchronized (this) { // deliver messages one at a time, as before
					listener.handleMessage(msg);
				}
			}
		} catch (EOFException | ClosedChannelException e) {
			// client disconnected or timed out
		} catch (IOException | RuntimeException e) {
			LOG.warn("Failed to handle IPC message, closing connection", e);
		} finally {
			connections.remove(ch);
		}
	}

	private static void closeQuietly(SocketChannel ch) {
		try {
			ch.close();
		} catch (IOException e) {
			LOG.trace("Failed to close IPC connection", e);
		}
	}

	@Override
	public void send(IpcMessage message, Executor executor) {
		executor.execute(() -> {
			try (var ch = serverSocketChannel.accept()) {
				message.send(ch);
			} catch (IOException e) {
				LOG.error("Failed to send IPC message", e);
			}
		});
	}

	@Override
	public void close() throws IOException {
		try {
			serverSocketChannel.close();
			connections.forEach(Server::closeQuietly);
		} finally {
			readTimeoutScheduler.shutdownNow();
			Files.deleteIfExists(socketPath);
			LOG.debug("IPC server closed");
		}
	}
}
