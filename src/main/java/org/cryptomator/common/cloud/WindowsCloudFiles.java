package org.cryptomator.common.cloud;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * Windows implementation reading cloud placeholder state from the file attributes. Metadata only, never reads content.
 */
class WindowsCloudFiles implements PlaceholderDetector {

	@Override
	public AvailabilityState availabilityOf(Path file) {
		try {
			Object attributes = Files.getAttribute(file, "dos:attributes", LinkOption.NOFOLLOW_LINKS);
			return AttributeMapping.availability((Integer) attributes);
		} catch (Exception e) {
			return AvailabilityState.UNKNOWN;
		}
	}
}
