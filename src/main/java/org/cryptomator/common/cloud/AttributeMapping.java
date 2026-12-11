package org.cryptomator.common.cloud;

/**
 * Maps Windows file attribute masks to {@link AvailabilityState}.
 */
final class AttributeMapping {

	static final int OFFLINE = 0x00001000;
	static final int RECALL_ON_OPEN = 0x00040000;
	static final int RECALL_ON_DATA_ACCESS = 0x00400000;

	private static final int ONLINE_ONLY_MASK = OFFLINE | RECALL_ON_OPEN | RECALL_ON_DATA_ACCESS;

	private AttributeMapping() {}

	/**
	 * @param attributes Windows file attribute mask
	 * @return {@link AvailabilityState#ONLINE_ONLY} if the attributes indicate that the content may not be fully local ({@code OFFLINE}, {@code RECALL_ON_OPEN} or {@code RECALL_ON_DATA_ACCESS}), otherwise {@link AvailabilityState#LOCAL} (attributes do not indicate this, not a guarantee that a read succeeds)
	 */
	static AvailabilityState availability(int attributes) {
		return (attributes & ONLINE_ONLY_MASK) != 0 ? AvailabilityState.ONLINE_ONLY : AvailabilityState.LOCAL;
	}
}
