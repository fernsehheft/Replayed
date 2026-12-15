package com.fernsehheft.replayed.core.storage;

import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.replay.ReplayFormat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The folder of saved replays ({@code .minecraft/replayed/} on Fabric).
 *
 * <p>File names are human-readable: {@code <date>_<time>_<world>_<cause>.rpl.gz}. Renaming a replay
 * renames its file; the date and death details stay inside the file.
 */
public final class ReplayLibrary {
	private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);
	private static final int MAX_NAME_LENGTH = 64;

	private final Path directory;

	public ReplayLibrary(Path directory) {
		this.directory = directory;
	}

	public Path directory() {
		return directory;
	}

	/** One saved replay as shown in the browser. {@code header} is {@code null} if the file can not be read. */
	public record Entry(Path file, String name, long size, ReplayCodec.Header header, String error) {
		public boolean isReadable() {
			return header != null;
		}
	}

	/** Saves a replay under a generated name and returns the file. */
	public Path save(Replay replay) throws IOException {
		Files.createDirectories(directory);
		String base = FILE_TIME.format(Instant.ofEpochMilli(replay.death().timestamp()).atZone(ZoneId.systemDefault()))
				+ "_" + sanitize(replay.metadata().worldName())
				+ "_" + replay.death().cause().shortName();
		Path file = uniqueFile(base);
		// Written under a temporary name first, so a crash never leaves a half-written replay behind.
		// (Not Files.createTempFile: that would make the file readable by its owner only.)
		Path temp = directory.resolve(".saving-" + UUID.randomUUID() + ".tmp");
		try {
			try (OutputStream out = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
				ReplayCodec.write(replay, out);
			}
			moveAtomically(temp, file);
		} finally {
			Files.deleteIfExists(temp);
		}
		return file;
	}

	/** Lists all replay files, newest first. Unreadable files are included with an error message. */
	public List<Entry> list() throws IOException {
		List<Entry> entries = new ArrayList<>();
		if (!Files.isDirectory(directory)) {
			return entries;
		}
		try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*" + ReplayFormat.FILE_EXTENSION)) {
			for (Path file : files) {
				entries.add(readEntry(file));
			}
		}
		entries.sort(Comparator.comparingLong(ReplayLibrary::sortKey).reversed());
		return entries;
	}

	public Replay load(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return ReplayCodec.read(in);
		}
	}

	/** Renames a replay file; returns the new path. The name is sanitized and made unique. */
	public Path rename(Path file, String newName) throws IOException {
		String base = sanitize(newName);
		if (base.isEmpty()) {
			throw new IOException("Empty name");
		}
		if (displayName(file).equals(base)) {
			return file;
		}
		Path target = uniqueFile(base);
		moveAtomically(file, target);
		return target;
	}

	public void delete(Path file) throws IOException {
		Files.deleteIfExists(file);
	}

	/** File name without the replay extension. */
	public static String displayName(Path file) {
		String name = file.getFileName().toString();
		return name.endsWith(ReplayFormat.FILE_EXTENSION)
				? name.substring(0, name.length() - ReplayFormat.FILE_EXTENSION.length())
				: name;
	}

	/**
	 * Turns arbitrary text into a safe file name part: letters, digits, '-', '_' and '.' are kept,
	 * spaces become '-', everything else is dropped. Works the same on every operating system.
	 */
	public static String sanitize(String text) {
		if (text == null) {
			return "";
		}
		StringBuilder result = new StringBuilder();
		for (char c : text.trim().toCharArray()) {
			if (Character.isLetterOrDigit(c) && c < 128 || c == '-' || c == '_' || c == '.') {
				result.append(c);
			} else if (Character.isWhitespace(c)) {
				result.append('-');
			}
		}
		String cleaned = result.toString().replaceAll("-{2,}", "-").replaceAll("^[.-]+", "");
		return cleaned.length() > MAX_NAME_LENGTH ? cleaned.substring(0, MAX_NAME_LENGTH) : cleaned;
	}

	private Entry readEntry(Path file) {
		long size = 0;
		try {
			size = Files.size(file);
			try (InputStream in = Files.newInputStream(file)) {
				return new Entry(file, displayName(file), size, ReplayCodec.readHeader(in), null);
			}
		} catch (IOException | RuntimeException e) {
			return new Entry(file, displayName(file), size, null, e.getMessage());
		}
	}

	private static long sortKey(Entry entry) {
		if (entry.header() != null) {
			return entry.header().death().timestamp();
		}
		try {
			return Files.getLastModifiedTime(entry.file()).toMillis();
		} catch (IOException e) {
			return 0L;
		}
	}

	private Path uniqueFile(String base) {
		String safeBase = base.isEmpty() ? "replay" : base;
		Path file = directory.resolve(safeBase + ReplayFormat.FILE_EXTENSION);
		for (int i = 2; Files.exists(file); i++) {
			file = directory.resolve(safeBase + "-" + i + ReplayFormat.FILE_EXTENSION);
		}
		return file;
	}

	private static void moveAtomically(Path from, Path to) throws IOException {
		try {
			Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from, to);
		}
	}
}
