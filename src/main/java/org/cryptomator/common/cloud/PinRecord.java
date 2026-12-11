package org.cryptomator.common.cloud;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Per-vault record of the files whose pin state the app changed from {@link PinState#DEFAULT} to {@link PinState#PINNED}.
 * <p>
 * Stored outside the vault as an append-only log, one line per state change: {@code <state>:<path>}, where the path is a ciphertext path relative to the vault root with {@code /} as separator. No cleartext and no absolute paths. The last line of a path wins.
 * <ul>
 *     <li>{@link State#REQUESTED} is written before the pin write. It never authorizes a reset.</li>
 *     <li>{@link State#PINNED} is written only after the pin write succeeded. Only paths in this state are {@link #owned() owned}.</li>
 *     <li>{@link State#RELEASED} is written before a reset and when another program changed the file.</li>
 * </ul>
 * A failed or interrupted attempt therefore leaves at worst a pin that the app does not reset, never an ownership claim for a change the app did not make.
 * An unreadable or corrupt record is treated as empty and replaced on the next write.
 */
final class PinRecord {

	enum State {
		REQUESTED,
		PINNED,
		RELEASED
	}

	private static final Logger LOG = LoggerFactory.getLogger(PinRecord.class);
	private static final String SEPARATOR = "/";
	private static final String STATE_SEPARATOR = ":"; // not allowed in a path name
	private static final Pattern VALID_NAME = Pattern.compile("[^\\\\/:*?\"<>|\\p{Cntrl}]+");

	private final Path file;
	private final Map<Path, State> entries;
	private boolean replaceOnWrite;
	private boolean compactable;

	private PinRecord(Path file, Map<Path, State> entries, boolean replaceOnWrite) {
		this.file = file;
		this.entries = entries;
		this.replaceOnWrite = replaceOnWrite;
	}

	static PinRecord load(Path file) {
		try {
			var entries = new LinkedHashMap<Path, State>();
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				int i = line.indexOf(STATE_SEPARATOR);
				var state = i < 0 ? null : parseState(line.substring(0, i));
				var entry = i < 0 ? null : parse(line.substring(i + 1));
				if (state == null || entry == null) {
					LOG.warn("Offline structure record is corrupt, treating it as empty.");
					return new PinRecord(file, new LinkedHashMap<>(), true);
				}
				entries.put(entry, state);
			}
			return new PinRecord(file, entries, false);
		} catch (NoSuchFileException e) {
			return new PinRecord(file, new LinkedHashMap<>(), false);
		} catch (IOException e) {
			LOG.warn("Offline structure record is unreadable, treating it as empty.", e);
			return new PinRecord(file, new LinkedHashMap<>(), true);
		}
	}

	private static State parseState(String name) {
		return Arrays.stream(State.values()).filter(s -> s.name().toLowerCase(Locale.ROOT).equals(name)).findFirst().orElse(null);
	}

	private static Path parse(String line) {
		var names = line.split(SEPARATOR, -1);
		for (String name : names) {
			if (!VALID_NAME.matcher(name).matches() || name.equals(".") || name.equals("..")) {
				return null;
			}
		}
		return Path.of(names[0], Arrays.copyOfRange(names, 1, names.length));
	}

	private static String format(Path relative) {
		var names = new ArrayList<String>();
		relative.forEach(name -> names.add(name.toString()));
		return String.join(SEPARATOR, names);
	}

	private static String format(Path relative, State state) {
		return state.name().toLowerCase(Locale.ROOT) + STATE_SEPARATOR + format(relative);
	}

	/**
	 * @param relative ciphertext path relative to the vault root
	 * @return the last recorded state, or null if the path is not recorded
	 */
	State stateOf(Path relative) {
		return entries.get(relative);
	}

	/**
	 * @return paths whose pin state the app changed and has not released since
	 */
	List<Path> owned() {
		return entries.entrySet().stream().filter(e -> e.getValue() == State.PINNED).map(Map.Entry::getKey).toList();
	}

	/**
	 * Records the state and writes it to disk before returning.
	 *
	 * @param relative ciphertext path relative to the vault root
	 * @param state the new state
	 * @throws IOException if the state cannot be written; then the previous state remains in effect
	 */
	void record(Path relative, State state) throws IOException {
		if (relative.isAbsolute() || parse(format(relative)) == null) {
			throw new IllegalArgumentException("Not a relative ciphertext path");
		}
		if (replaceOnWrite) {
			var all = new ArrayList<String>();
			entries.forEach((p, s) -> all.add(format(p, s)));
			all.add(format(relative, state));
			replace(all);
		} else {
			Files.createDirectories(file.getParent());
			Files.writeString(file, format(relative, state) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.DSYNC);
		}
		entries.remove(relative); // keep the order of the log
		entries.put(relative, state);
		compactable = true;
	}

	/**
	 * Ends the ownership of the path and writes this to disk before returning. If the state cannot be appended, the record is rewritten without the ownership, and if that fails too, the record file is deleted: losing all ownership is safe, a reset of a later pin of another program is not.
	 * In this instance, the path is no longer {@link #owned() owned} even if this fails.
	 *
	 * @param relative ciphertext path relative to the vault root
	 * @throws IOException if the ownership may still be on disk
	 */
	void release(Path relative) throws IOException {
		try {
			record(relative, State.RELEASED);
		} catch (IOException e) {
			entries.remove(relative);
			entries.put(relative, State.RELEASED);
			compactable = true;
			try {
				replace(owned().stream().map(p -> format(p, State.PINNED)).toList());
			} catch (IOException e2) {
				e.addSuppressed(e2);
				try {
					Files.deleteIfExists(file);
					replaceOnWrite = true; // the next write restores the other entries
				} catch (IOException e3) {
					e.addSuppressed(e3);
					throw e;
				}
			}
		}
	}

	/**
	 * Rewrites the record with the {@link #owned() owned} paths only, if anything was recorded since loading. Deletes the record file if no path is owned.
	 * A failure leaves the log as it is, which is still valid.
	 *
	 * @throws IOException if the record cannot be written
	 */
	void compact() throws IOException {
		if (!compactable) {
			return;
		}
		replace(owned().stream().map(p -> format(p, State.PINNED)).toList());
		entries.values().removeIf(s -> s != State.PINNED);
		compactable = false;
	}

	private void replace(List<String> lines) throws IOException {
		if (lines.isEmpty()) {
			Files.deleteIfExists(file);
		} else {
			Files.createDirectories(file.getParent());
			var tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.write(tmp, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, StandardOpenOption.DSYNC);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		replaceOnWrite = false;
	}
}
