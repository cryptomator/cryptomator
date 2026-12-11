package org.cryptomator.common.cloud;

/**
 * Local availability of a file as indicated by its file attributes. This is a hint only, it never decides on its own whether a read succeeds.
 */
public enum AvailabilityState {

	/**
	 * The attributes do not indicate that the content may not be fully local. This is not a guarantee that reading the file succeeds.
	 */
	LOCAL,

	/**
	 * The attributes indicate that the content may not be fully local ({@code OFFLINE}, {@code RECALL_ON_OPEN} or {@code RECALL_ON_DATA_ACCESS}).
	 */
	ONLINE_ONLY,

	/**
	 * The attributes are unreadable or not classifiable. Never to be treated as {@link #ONLINE_ONLY}.
	 */
	UNKNOWN
}
