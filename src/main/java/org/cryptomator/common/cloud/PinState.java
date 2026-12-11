package org.cryptomator.common.cloud;

/**
 * Per-file setting of a cloud storage client that decides whether a file is kept on the device.
 */
public enum PinState {

	/**
	 * Requests that the file is always kept on this device.
	 */
	PINNED,

	/**
	 * The file may be freed to save disk space.
	 */
	UNPINNED,

	/**
	 * The file follows the default (parent) setting.
	 */
	DEFAULT
}
