package com.fernsehheft.replayed.core.replay;

/**
 * Constants describing the replay file format.
 *
 * <p>The binary codec itself is added together with saving support; the version constant lives
 * here already so that every replay created in memory carries it from the start.
 */
public final class ReplayFormat {
	/** Magic bytes at the start of every replay file: ASCII "RPLY". */
	public static final int MAGIC = 0x52504C59;

	/** Current format version. Increase it whenever the binary layout changes. */
	public static final int CURRENT_VERSION = 1;

	/** File extension of saved replays. */
	public static final String FILE_EXTENSION = ".rpl.gz";

	private ReplayFormat() {
	}
}
