package org.cryptomator.common.cloud;

/**
 * Result of {@link CloudErrorClassifier#classify}, used for the unlock error and the vault state.
 */
public enum UnlockFailureKind {

	/**
	 * A critical vault file could not be read and its attributes indicate it may not be fully local.
	 */
	CLOUD_FILE_UNAVAILABLE,

	/**
	 * Any other failure; handled as without cloud placeholder support.
	 */
	OTHER
}
