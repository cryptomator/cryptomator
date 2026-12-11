package org.cryptomator.common.cloud;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Reads and changes the pin state of files. Metadata only, never reads or changes file content.
 * <p>
 * Writing a pin state is a request to the cloud storage client. Whether the file is then kept on the device is only known after re-reading its {@link AvailabilityState}.
 */
public interface PinStateAccess {

	/**
	 * @param file the file to query
	 * @return the current pin state of the file
	 * @throws IOException if the state cannot be read
	 */
	PinState pinStateOf(Path file) throws IOException;

	/**
	 * Changes the pin bits only if the current pin state is {@code expected}, all other attributes are kept. The current state is read again immediately before the write.
	 * <p>
	 * Windows has no atomic conditional attribute write: a change by another process between that read and the write cannot be fully excluded.
	 *
	 * @param file the file to change
	 * @param expected the pin state the file must have now
	 * @param state the new pin state
	 * @return true if the state was written, false if the current state was not {@code expected} and nothing was written
	 * @throws IOException if the state cannot be read or changed
	 */
	boolean setPinState(Path file, PinState expected, PinState state) throws IOException;

	/**
	 * Checks whether the platform reports the directory as managed by a cloud storage client that accepts pin states (on Windows: inside a cloud files sync root). Says nothing about how a specific client handles them.
	 *
	 * @param directory the directory to check
	 * @return true if pin states can be requested for this directory
	 */
	boolean supportsPinning(Path directory);

	/**
	 * @return false on platforms without an implementation
	 */
	boolean isPlatformSupported();
}
