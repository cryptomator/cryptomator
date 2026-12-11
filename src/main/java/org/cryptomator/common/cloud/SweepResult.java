package org.cryptomator.common.cloud;

/**
 * Outcome of one run of {@link OfflineStructureManager}. A pin request is not counted as success: only {@code confirmedLocal} files are known to be on this device.
 *
 * @param requested pin states written in this run (for {@link OfflineStructureManager#disable disable}: pins reset to the default)
 * @param confirmedLocal planned files that are pinned and whose attributes, re-read after the run, no longer indicate online-only content
 * @param pending planned files that are pinned, but re-read as {@link AvailabilityState#ONLINE_ONLY ONLINE_ONLY} (including pinned, but not fully downloaded) or {@link AvailabilityState#UNKNOWN UNKNOWN}: requested, download in progress or not yet possible
 * @param skipped files left unchanged: unpinned by the user or another program, changed since the app pinned them, removed, or no longer a regular file inside the vault
 * @param failed files whose pin state could not be read, recorded or changed, and parts of the vault that could not be scanned
 */
public record SweepResult(int requested, int confirmedLocal, int pending, int skipped, int failed) {

	static final SweepResult NONE = new SweepResult(0, 0, 0, 0, 0);

}
