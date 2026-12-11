package org.cryptomator.common.cloud;

import java.nio.file.Path;

/**
 * Fallback for platforms without cloud placeholder support. Reports no knowledge and supports no pinning.
 */
public class UnsupportedCloudFiles implements CloudFiles {

	@Override
	public AvailabilityState availabilityOf(Path file) {
		return AvailabilityState.UNKNOWN;
	}

	@Override
	public PinState pinStateOf(Path file) {
		return PinState.DEFAULT;
	}

	@Override
	public boolean setPinState(Path file, PinState expected, PinState state) {
		throw new UnsupportedOperationException("Pin states are not supported on this platform");
	}

	@Override
	public boolean supportsPinning(Path directory) {
		return false;
	}

	@Override
	public boolean isPlatformSupported() {
		return false;
	}
}
