package org.cryptomator.common.cloud;

/**
 * Combines both cloud file capabilities so that one platform implementation can be bound to both interfaces.
 */
interface CloudFiles extends PlaceholderDetector, PinStateAccess {

}
