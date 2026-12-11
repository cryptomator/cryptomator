package org.cryptomator.common.cloud;

import java.nio.file.Path;

/**
 * Reads the cloud placeholder hint of a file from its metadata.
 */
public interface PlaceholderDetector {

	/**
	 * Determines the availability hint of a file. Metadata only, never reads content, never throws.
	 *
	 * @param file the file to check
	 * @return the availability state, {@link AvailabilityState#UNKNOWN} if it cannot be determined
	 */
	AvailabilityState availabilityOf(Path file);
}
