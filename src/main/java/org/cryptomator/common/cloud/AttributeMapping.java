package org.cryptomator.common.cloud;

/**
 * Maps Windows file attribute masks to {@link AvailabilityState} and {@link PinState}.
 */
final class AttributeMapping {

	static final int OFFLINE = 0x00001000;
	static final int RECALL_ON_OPEN = 0x00040000;
	static final int RECALL_ON_DATA_ACCESS = 0x00400000;
	static final int PINNED = 0x00080000;
	static final int UNPINNED = 0x00100000;

	private static final int ONLINE_ONLY_MASK = OFFLINE | RECALL_ON_OPEN | RECALL_ON_DATA_ACCESS;

	private AttributeMapping() {}

	/**
	 * @param attributes Windows file attribute mask
	 * @return {@link AvailabilityState#ONLINE_ONLY} if the attributes indicate that the content may not be fully local ({@code OFFLINE}, {@code RECALL_ON_OPEN} or {@code RECALL_ON_DATA_ACCESS}), otherwise {@link AvailabilityState#LOCAL} (attributes do not indicate this, not a guarantee that a read succeeds)
	 */
	static AvailabilityState availability(int attributes) {
		return (attributes & ONLINE_ONLY_MASK) != 0 ? AvailabilityState.ONLINE_ONLY : AvailabilityState.LOCAL;
	}

	/**
	 * @param attributes Windows file attribute mask
	 * @return the pin state, {@code PINNED} wins if both pin bits are set
	 */
	static PinState pinState(int attributes) {
		if ((attributes & PINNED) != 0) {
			return PinState.PINNED;
		} else if ((attributes & UNPINNED) != 0) {
			return PinState.UNPINNED;
		} else {
			return PinState.DEFAULT;
		}
	}

	/**
	 * @param attributes Windows file attribute mask
	 * @param state the requested pin state
	 * @return {@code attributes} with both pin bits cleared and the bit of {@code state} set, all other bits unchanged
	 */
	static int withPinState(int attributes, PinState state) {
		int cleared = attributes & ~(PINNED | UNPINNED);
		return switch (state) {
			case PINNED -> cleared | PINNED;
			case UNPINNED -> cleared | UNPINNED;
			case DEFAULT -> cleared;
		};
	}
}
