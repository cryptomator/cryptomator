package org.cryptomator.common.cloud;

import org.cryptomator.common.Environment;
import org.cryptomator.common.vaults.Vault;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.inject.Inject;
import javax.inject.Singleton;
import javafx.collections.ObservableList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Keeps the vault structure (vault config, masterkey file named by the vault config, directory, long name and symlink files) available offline by requesting the cloud storage client to pin it. Content files are never pinned.
 * <p>
 * Runs on the background executor, one run per vault at a time, only for vaults in the vault list. Pin states are written only while the option is enabled.
 * The intent to change a file from {@link PinState#DEFAULT} to {@link PinState#PINNED} is recorded in a {@link PinRecord} before the change, the change itself only after it succeeded. {@link #disable(Vault)} resets only files whose change is recorded and that are still pinned.
 * Each write follows the durable record write and is preceded by a fresh read of the pin state, a check that the file is a regular file whose real path is inside the vault, and a check that the option was not changed since the run started.
 * The write itself is conditional: {@link PinStateAccess#setPinState} reads the state again immediately before the native write and writes nothing if it is not the expected one. Ownership is recorded only for a {@link PinState#DEFAULT} to {@link PinState#PINNED} change that the app wrote.
 * Windows has no atomic conditional attribute write, so a change by another process in the short interval between that last read and the write cannot be fully excluded.
 * A pin that cannot be recorded is undone right away, so every pin of the app is either recorded or undone.
 * When a run sees that a recorded file is no longer pinned, the ownership ends before anything else. If that cannot be written, no reset of the file is done in this session. After a restart, such a file cannot be told apart from a file whose pin another program removed and restored while the app was not running.
 * If the vault cannot be scanned, the returned future completes exceptionally. Parts of the vault that cannot be scanned count as {@link SweepResult#failed() failed}.
 * <p>
 * Callers must call {@link #enable(Vault)} or {@link #disable(Vault)} after each change of the option; runs started before stop writing.
 */
@Singleton
public class OfflineStructureManager {

	private static final Logger LOG = LoggerFactory.getLogger(OfflineStructureManager.class);
	private static final String RECORD_DIR_NAME = "offline-structure";
	private static final Pattern VALID_VAULT_ID = Pattern.compile("[A-Za-z0-9_-]+");

	private final ObservableList<Vault> vaultList;
	private final PlaceholderDetector detector;
	private final PinStateAccess pinStates;
	private final ExecutorService executor;
	private final Path recordDir;
	private final ConcurrentMap<String, Object> runLocks = new ConcurrentHashMap<>();
	private final ConcurrentMap<String, AtomicLong> generations = new ConcurrentHashMap<>(); // increased on each option change
	private final ConcurrentMap<String, Set<Path>> unreleased = new ConcurrentHashMap<>(); // ownership ended, but possibly still on disk

	@Inject
	OfflineStructureManager(ObservableList<Vault> vaultList, PlaceholderDetector detector, PinStateAccess pinStates, ExecutorService executor, Environment env) {
		// stored next to the settings file
		this(vaultList, detector, pinStates, executor, env.getSettingsPath().findFirst().map(p -> p.toAbsolutePath().resolveSibling(RECORD_DIR_NAME)).orElse(null));
	}

	OfflineStructureManager(ObservableList<Vault> vaultList, PlaceholderDetector detector, PinStateAccess pinStates, ExecutorService executor, @Nullable Path recordDir) {
		this.vaultList = vaultList;
		this.detector = detector;
		this.pinStates = pinStates;
		this.executor = executor;
		this.recordDir = recordDir;
	}

	/**
	 * @return false if the option is not offered on this platform
	 */
	public boolean isPlatformSupported() {
		return pinStates.isPlatformSupported();
	}

	/**
	 * Checks in the background whether pin states can be requested for the vault directory.
	 *
	 * @param vault the vault
	 * @return true if the option can be used for this vault
	 */
	public CompletableFuture<Boolean> supportsPinning(Vault vault) {
		return CompletableFuture.supplyAsync(() -> pinStates.isPlatformSupported() && pinStates.supportsPinning(vault.getPath()), executor);
	}

	/**
	 * Requests to pin the vault structure after the user enabled the option. Same as {@link #sweep(Vault)}.
	 *
	 * @param vault a vault from the vault list
	 * @return the result, {@link SweepResult#NONE} if the option is disabled or not supported
	 */
	public CompletableFuture<SweepResult> enable(Vault vault) {
		optionChanged(vault);
		return sweep(vault);
	}

	/**
	 * Requests to pin vault structure files that are not pinned yet, e.g. new directories. Does nothing if the option is disabled.
	 *
	 * @param vault a vault from the vault list
	 * @return the result, {@link SweepResult#NONE} if the option is disabled or not supported
	 */
	public CompletableFuture<SweepResult> sweep(Vault vault) {
		long generation = generation(vault).get();
		if (!isEnabled(vault)) {
			return CompletableFuture.completedFuture(SweepResult.NONE);
		}
		return runInBackground(vault, () -> pin(vault, generation));
	}

	/**
	 * Resets recorded files that are still pinned to the default after the user disabled the option. Files pinned or unpinned before the app acted, or changed afterwards by the user or another program, are left as they are.
	 *
	 * @param vault a vault from the vault list
	 * @return the result, {@link SweepResult#NONE} if the option is enabled or nothing is recorded
	 */
	public CompletableFuture<SweepResult> disable(Vault vault) {
		long generation = optionChanged(vault);
		if (isEnabled(vault)) {
			return CompletableFuture.completedFuture(SweepResult.NONE);
		}
		return runInBackground(vault, () -> reset(vault, generation));
	}

	private AtomicLong generation(Vault vault) {
		return generations.computeIfAbsent(vault.getId(), _ -> new AtomicLong());
	}

	private long optionChanged(Vault vault) {
		return generation(vault).incrementAndGet();
	}

	// checked right before every write: the option has the value the run needs and was not changed since the run started
	private boolean isCurrent(Vault vault, long generation, boolean enabled) {
		return generation(vault).get() == generation && isEnabled(vault) == enabled;
	}

	private CompletableFuture<SweepResult> runInBackground(Vault vault, Supplier<SweepResult> run) {
		return CompletableFuture.supplyAsync(() -> {
			synchronized (runLocks.computeIfAbsent(vault.getId(), _ -> new Object())) {
				return run.get();
			}
		}, executor).whenComplete((_, e) -> {
			if (e != null) {
				LOG.warn("Keeping the structure of vault {} offline failed.", vault.getId(), e);
			}
		});
	}

	private SweepResult pin(Vault vault, long generation) {
		if (!isCurrent(vault, generation, true) || !isListed(vault) || !pinStates.isPlatformSupported() || !pinStates.supportsPinning(vault.getPath())) {
			return SweepResult.NONE;
		}
		var record = loadRecord(vault);
		if (record == null) {
			return SweepResult.NONE;
		}
		var root = vault.getPath();
		Path realRoot;
		VaultTree tree;
		try {
			realRoot = root.toRealPath();
			tree = new VaultTreeScanner(detector).scan(root, keyFiles(vault));
		} catch (IOException e) {
			// an error, not an empty result: that would look like success
			throw new UncheckedIOException("Scanning the vault failed.", e);
		}
		var planned = PinPlanner.plan(tree);
		warnIfLowDiskSpace(vault, planned);
		int requested = 0, skipped = 0, failed = tree.failed().size(); // a part of the vault that could not be scanned may hide structure files
		tree.failed().forEach(relative -> LOG.debug("Scanning {} failed.", relative));
		// recorded files that are not planned any more, e.g. removed or replaced by a link, are no longer the app's change unless still in the state the app left them
		var plannedPaths = planned.stream().map(VaultEntry::relativePath).collect(Collectors.toSet());
		for (var relative : record.owned()) {
			try {
				if (!plannedPaths.contains(relative) && !isStillTheAppsPin(root.resolve(relative), realRoot, relative) && !release(vault, record, relative)) {
					failed++;
				}
			} catch (IOException | RuntimeException e) {
				LOG.debug("Checking {} failed, the record is kept.", relative, e); // a reset re-checks it
			}
		}
		var pinned = new ArrayList<Path>();
		for (var entry : planned) {
			if (!isCurrent(vault, generation, true)) {
				LOG.debug("Option changed during the run, stopping.");
				break;
			}
			var relative = entry.relativePath();
			var file = root.resolve(relative);
			try {
				var state = pinStates.pinStateOf(file);
				if (state != PinState.PINNED && record.stateOf(relative) == PinRecord.State.PINNED && !release(vault, record, relative)) {
					// the app's pin was removed by the user or another program; until this is recorded, nothing else is done with the file
					failed++;
					continue;
				}
				switch (state) {
					case PINNED -> pinned.add(relative);
					case UNPINNED -> skipped++; // set by the user or another program, left as it is
					case DEFAULT -> {
						if (!isRegularFileInsideVault(file, realRoot, relative)) {
							LOG.debug("Skipping {}: not a regular file inside the vault.", relative);
							skipped++;
							continue;
						}
						if (record.stateOf(relative) != PinRecord.State.REQUESTED) {
							record.record(relative, PinRecord.State.REQUESTED);
						}
						// re-check after the durable record write, immediately before the pin write
						var current = pinStates.pinStateOf(file);
						if (current == PinState.PINNED) {
							pinned.add(relative); // pinned by another program meanwhile, not the app's change
							continue;
						} else if (current != PinState.DEFAULT || !isRegularFileInsideVault(file, realRoot, relative)) {
							LOG.debug("Skipping {}: changed before the write.", relative);
							skipped++;
							continue;
						} else if (!isCurrent(vault, generation, true)) {
							continue; // the loop stops
						}
						if (!pinStates.setPinState(file, PinState.DEFAULT, PinState.PINNED)) {
							// changed by another program right before the write: nothing written, not the app's change
							if (pinStates.pinStateOf(file) == PinState.PINNED) {
								pinned.add(relative);
							} else {
								LOG.debug("Skipping {}: changed before the write.", relative);
								skipped++;
							}
							continue;
						}
						requested++;
						try {
							record.record(relative, PinRecord.State.PINNED);
							unreleased(vault).remove(relative);
							pinned.add(relative);
						} catch (IOException e) {
							// a pin that is not recorded could never be reset, so it is undone
							LOG.warn("Recording the pin of a file of vault {} failed.", vault.getId(), e);
							undoPin(file, realRoot, relative);
							failed++;
						}
					}
				}
			} catch (IOException | RuntimeException e) {
				if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS) && (record.stateOf(relative) != PinRecord.State.PINNED || release(vault, record, relative))) {
					skipped++; // removed, and no longer the app's change
				} else {
					LOG.debug("Pinning {} failed.", relative, e);
					failed++;
				}
			}
		}
		compact(vault, record);
		// a pin is a request only: re-read whether the content is local now
		int confirmedLocal = 0, pending = 0;
		for (var relative : pinned) {
			if (detector.availabilityOf(root.resolve(relative)) == AvailabilityState.LOCAL) {
				confirmedLocal++;
			} else {
				pending++;
			}
		}
		var result = new SweepResult(requested, confirmedLocal, pending, skipped, failed);
		if (pending > 0 || failed > 0) {
			LOG.warn("Keeping the structure of vault {} offline is incomplete: {}", vault.getId(), result);
		} else {
			LOG.debug("Kept the structure of vault {} offline: {}", vault.getId(), result);
		}
		return result;
	}

	private SweepResult reset(Vault vault, long generation) {
		if (!isCurrent(vault, generation, false) || !isListed(vault) || !pinStates.isPlatformSupported()) {
			return SweepResult.NONE;
		}
		var record = loadRecord(vault);
		if (record == null || record.owned().isEmpty()) {
			return SweepResult.NONE;
		}
		var root = vault.getPath();
		Path realRoot;
		try {
			realRoot = root.toRealPath();
		} catch (IOException e) {
			// the record is kept; an error, not an empty result: that would look like success
			throw new UncheckedIOException("Vault not accessible.", e);
		}
		int requested = 0, skipped = 0, failed = 0;
		for (var relative : record.owned()) {
			if (!isCurrent(vault, generation, false)) {
				LOG.debug("Option changed during the run, stopping.");
				break;
			}
			var file = root.resolve(relative);
			try {
				if (!isStillTheAppsPin(file, realRoot, relative)) {
					if (release(vault, record, relative)) {
						skipped++;
					} else {
						failed++;
					}
					continue;
				}
				// ownership ends before the write, so a failure to record it afterwards cannot lead to resetting a later change of another program
				record.record(relative, PinRecord.State.RELEASED);
				// re-check after the durable record write, immediately before the reset
				if (pinStates.pinStateOf(file) != PinState.PINNED || !isRegularFileInsideVault(file, realRoot, relative)) {
					skipped++;
					continue;
				} else if (!isCurrent(vault, generation, false)) {
					reclaim(vault, record, relative); // the pin stays and is still the app's change
					continue; // the loop stops
				}
				if (resetPinState(vault, record, file, relative)) {
					requested++;
				} else {
					skipped++; // changed by another program right before the write, left as it is
				}
			} catch (IOException | RuntimeException e) {
				if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS) && release(vault, record, relative)) {
					skipped++;
				} else {
					LOG.debug("Resetting the pin state of {} failed.", relative, e);
					failed++;
				}
			}
		}
		compact(vault, record);
		var result = new SweepResult(requested, 0, 0, skipped, failed);
		if (failed > 0) {
			LOG.warn("Resetting the offline structure of vault {} is incomplete: {}", vault.getId(), result);
		} else {
			LOG.debug("Reset the offline structure of vault {}: {}", vault.getId(), result);
		}
		return result;
	}

	// writes only if the file is still pinned; if the reset fails while the file is still pinned, the ownership is kept so that a later run can retry
	private boolean resetPinState(Vault vault, PinRecord record, Path file, Path relative) throws IOException {
		try {
			return pinStates.setPinState(file, PinState.PINNED, PinState.DEFAULT);
		} catch (IOException | RuntimeException e) {
			try {
				if (pinStates.pinStateOf(file) == PinState.PINNED) {
					reclaim(vault, record, relative);
				}
			} catch (IOException | RuntimeException e2) {
				LOG.debug("Keeping the record of a file of vault {} failed.", vault.getId(), e2);
			}
			throw e;
		}
	}

	// for a file released before a reset that did not happen; if this fails, the pin stays without being the app's change, which is safe
	private static void reclaim(Vault vault, PinRecord record, Path relative) {
		try {
			record.record(relative, PinRecord.State.PINNED);
		} catch (IOException e) {
			LOG.debug("Keeping the record of a file of vault {} failed.", vault.getId(), e);
		}
	}

	// only a recorded file still in the state the app left it, anything else was changed by the user or another program; a file that cannot be read counts as changed only if it was removed
	private boolean isStillTheAppsPin(Path file, Path realRoot, Path relative) throws IOException {
		try {
			return pinStates.pinStateOf(file) == PinState.PINNED && isRegularFileInsideVault(file, realRoot, relative) && !isContent(relative);
		} catch (IOException | RuntimeException e) {
			if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
				return false;
			}
			throw e;
		}
	}

	// undoes a pin of the app that could not be recorded, if the file is still in the state the app left it
	private void undoPin(Path file, Path realRoot, Path relative) {
		try {
			if (isRegularFileInsideVault(file, realRoot, relative)) {
				pinStates.setPinState(file, PinState.PINNED, PinState.DEFAULT);
			}
		} catch (IOException | RuntimeException e) {
			LOG.debug("Undoing the pin of {} failed.", relative, e);
		}
	}

	/**
	 * Ends the ownership of a file whose pin the app no longer holds: changed by the user or another program, removed, or no longer safe to write.
	 * If this cannot be written, the file stays in {@link #unreleased} and is not reset in this session; each later run retries.
	 *
	 * @return true if the ownership end is on disk
	 */
	private boolean release(Vault vault, PinRecord record, Path relative) {
		try {
			record.release(relative);
			unreleased(vault).remove(relative);
			return true;
		} catch (IOException e) {
			LOG.warn("Recording that a file of vault {} is no longer pinned by the app failed.", vault.getId(), e);
			unreleased(vault).add(relative);
			return false;
		}
	}

	private Set<Path> unreleased(Vault vault) {
		return unreleased.computeIfAbsent(vault.getId(), _ -> ConcurrentHashMap.newKeySet());
	}

	// the log on disk stays valid if this fails, only larger
	private static void compact(Vault vault, PinRecord record) {
		try {
			record.compact();
		} catch (IOException e) {
			LOG.debug("Compacting the offline structure record of vault {} failed.", vault.getId(), e);
		}
	}

	private boolean isEnabled(Vault vault) {
		return vault.getVaultSettings().keepStructureOffline.get();
	}

	private boolean isListed(Vault vault) {
		if (vaultList.contains(vault)) {
			return true;
		}
		LOG.warn("Vault {} is not in the vault list, not changing pin states.", vault.getId());
		return false;
	}

	private @Nullable PinRecord loadRecord(Vault vault) {
		if (recordDir == null || vault.getId() == null || !VALID_VAULT_ID.matcher(vault.getId()).matches()) {
			LOG.warn("No offline structure record available for vault {}, not changing pin states.", vault.getId());
			return null;
		}
		var record = PinRecord.load(recordDir.resolve(vault.getId() + ".txt"));
		// ownership that ended without being written: retried first, and never used for a reset
		for (var relative : List.copyOf(unreleased(vault))) {
			if (record.stateOf(relative) != PinRecord.State.PINNED) {
				unreleased(vault).remove(relative);
			} else {
				release(vault, record, relative);
			}
		}
		return record;
	}

	// the vault config and the masterkey file, if the key id of the vault config names a masterkey file inside the vault; none for Hub vaults
	private static Set<Path> keyFiles(Vault vault) {
		URI keyId = null;
		try {
			keyId = vault.getVaultConfigCache().get().getKeyId();
		} catch (IOException e) {
			LOG.debug("Unable to read key id of vault config.", e);
		}
		var root = vault.getPath().toAbsolutePath().normalize();
		return CloudErrorClassifier.criticalFiles(vault.getPath(), keyId).stream() //
				.map(f -> root.relativize(f.toAbsolutePath().normalize())) //
				.collect(Collectors.toUnmodifiableSet());
	}

	private static boolean isContent(Path relative) {
		return VaultFileClassifier.classify(relative, false, Set.of()) == VaultFileKind.CONTENT;
	}

	// re-check right before a write: still a regular file, no link, and the real path is the expected path inside the vault
	private static boolean isRegularFileInsideVault(Path file, Path realRoot, Path relative) {
		try {
			var attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			return attrs.isRegularFile() && !attrs.isSymbolicLink() && file.toRealPath().equals(realRoot.resolve(relative));
		} catch (IOException e) {
			return false;
		}
	}

	// a warning only, never a block: pinning makes the cloud storage client download these files
	private static void warnIfLowDiskSpace(Vault vault, List<VaultEntry> planned) {
		long bytes = planned.stream().filter(e -> e.availability() == AvailabilityState.ONLINE_ONLY).mapToLong(VaultEntry::size).sum();
		if (bytes == 0) {
			return;
		}
		try {
			long usable = Files.getFileStore(vault.getPath()).getUsableSpace();
			if (bytes > usable) {
				LOG.warn("Vault {}: the structure files not yet on this device have up to {} bytes, more than the {} bytes of free disk space.", vault.getId(), bytes, usable);
			}
		} catch (IOException e) {
			LOG.debug("Free disk space unknown.", e);
		}
	}
}
