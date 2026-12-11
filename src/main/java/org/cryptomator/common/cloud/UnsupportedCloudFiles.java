package org.cryptomator.common.cloud;

import java.nio.file.Path;

/**
 * Fallback for platforms without cloud placeholder support. Reports no knowledge.
 */
public class UnsupportedCloudFiles implements PlaceholderDetector {

	@Override
	public AvailabilityState availabilityOf(Path file) {
		return AvailabilityState.UNKNOWN;
	}
}
