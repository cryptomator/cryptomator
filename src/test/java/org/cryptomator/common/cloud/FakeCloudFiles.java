package org.cryptomator.common.cloud;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * In-memory {@link PlaceholderDetector} over a map of path to Windows attribute mask.
 */
public class FakeCloudFiles implements PlaceholderDetector {

	public static final int OFFLINE = AttributeMapping.OFFLINE;
	public static final int RECALL_ON_OPEN = AttributeMapping.RECALL_ON_OPEN;
	public static final int RECALL_ON_DATA_ACCESS = AttributeMapping.RECALL_ON_DATA_ACCESS;

	private final Map<Path, Integer> attributes = new HashMap<>();
	private final Set<Path> unreadable = new HashSet<>();

	public void setAttributes(Path file, int mask) {
		attributes.put(file, mask);
	}

	/** Makes attribute reads of this file fail, i.e. {@link AvailabilityState#UNKNOWN}. */
	public void makeUnreadable(Path file) {
		unreadable.add(file);
	}

	@Override
	public AvailabilityState availabilityOf(Path file) {
		if (unreadable.contains(file)) {
			return AvailabilityState.UNKNOWN;
		}
		return AttributeMapping.availability(attributes.getOrDefault(file, 0));
	}
}
