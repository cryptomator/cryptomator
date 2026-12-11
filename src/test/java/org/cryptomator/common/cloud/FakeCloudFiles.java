package org.cryptomator.common.cloud;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * In-memory {@link PlaceholderDetector} and {@link PinStateAccess} over a map of path to Windows attribute mask. Records every {@link #setPinState} call.
 * FAKE-TEST only: it models no cloud storage client, results obtained with it are no provider verification.
 */
public class FakeCloudFiles implements PlaceholderDetector, PinStateAccess {

	public static final int OFFLINE = AttributeMapping.OFFLINE;
	public static final int RECALL_ON_OPEN = AttributeMapping.RECALL_ON_OPEN;
	public static final int RECALL_ON_DATA_ACCESS = AttributeMapping.RECALL_ON_DATA_ACCESS;
	public static final int PINNED = AttributeMapping.PINNED;
	public static final int UNPINNED = AttributeMapping.UNPINNED;

	/** @param applied true if the state was written, false if the expected state did not match or the write failed */
	public record PinCall(Path file, PinState state, boolean applied) {}

	private final Map<Path, Integer> attributes = new HashMap<>();
	private final Set<Path> unreadable = new HashSet<>();
	private final List<PinCall> pinCalls = new ArrayList<>();
	private boolean platformSupported = true;
	private boolean pinningSupported = true;
	private boolean failOnSet = false;
	private Consumer<Path> onPinStateRead = _ -> {};
	private Consumer<Path> onPinStateWrite = _ -> {};

	public void setAttributes(Path file, int mask) {
		attributes.put(file, mask);
	}

	public int attributes(Path file) {
		return attributes.getOrDefault(file, 0);
	}

	/** Makes attribute reads of this file fail, i.e. {@link AvailabilityState#UNKNOWN} and an {@link IOException} for pin states. */
	public void makeUnreadable(Path file) {
		unreadable.add(file);
	}

	public void setPlatformSupported(boolean platformSupported) {
		this.platformSupported = platformSupported;
	}

	public void setPinningSupported(boolean pinningSupported) {
		this.pinningSupported = pinningSupported;
	}

	/** Makes every {@link #setPinState} call whose expected state matches fail; the call is still recorded. */
	public void setFailOnSet(boolean failOnSet) {
		this.failOnSet = failOnSet;
	}

	/** Runs before each {@link #pinStateOf} returns, e.g. to simulate another process changing the file. */
	public void setOnPinStateRead(Consumer<Path> onPinStateRead) {
		this.onPinStateRead = onPinStateRead;
	}

	/** Runs at the start of each {@link #setPinState} call, before the expected state is checked, e.g. to simulate another process changing the file after the caller's last read. */
	public void setOnPinStateWrite(Consumer<Path> onPinStateWrite) {
		this.onPinStateWrite = onPinStateWrite;
	}

	public List<PinCall> pinCalls() {
		return List.copyOf(pinCalls);
	}

	@Override
	public AvailabilityState availabilityOf(Path file) {
		if (unreadable.contains(file)) {
			return AvailabilityState.UNKNOWN;
		}
		return AttributeMapping.availability(attributes(file));
	}

	@Override
	public PinState pinStateOf(Path file) throws IOException {
		if (unreadable.contains(file)) {
			throw new IOException("unreadable");
		}
		onPinStateRead.accept(file);
		return AttributeMapping.pinState(attributes(file));
	}

	@Override
	public boolean setPinState(Path file, PinState expected, PinState state) throws IOException {
		onPinStateWrite.accept(file);
		if (unreadable.contains(file)) {
			pinCalls.add(new PinCall(file, state, false));
			throw new IOException("cannot read pin state");
		} else if (AttributeMapping.pinState(attributes(file)) != expected) {
			pinCalls.add(new PinCall(file, state, false));
			return false;
		} else if (failOnSet) {
			pinCalls.add(new PinCall(file, state, false));
			throw new IOException("cannot set pin state");
		}
		attributes.put(file, AttributeMapping.withPinState(attributes(file), state));
		pinCalls.add(new PinCall(file, state, true));
		return true;
	}

	@Override
	public boolean supportsPinning(Path directory) {
		return pinningSupported;
	}

	@Override
	public boolean isPlatformSupported() {
		return platformSupported;
	}
}
