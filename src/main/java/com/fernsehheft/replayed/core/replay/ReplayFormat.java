package com.fernsehheft.replayed.core.replay;

/**
 * Constants describing the replay file format.
 *
 * <p>The binary layout itself is implemented in {@code core.storage.ReplayCodec}.
 */
public final class ReplayFormat {
	/** Magic bytes at the start of every replay file: ASCII "RPLY". */
	public static final int MAGIC = 0x52504C59;

	/**
	 * Current format version. Increase it whenever the binary layout changes.
	 *
	 * <ul>
	 *     <li>1: frames, entities and death info</li>
	 *     <li>2: adds the world snapshot (blocks around the death)</li>
	 * </ul>
	 */
	public static final int CURRENT_VERSION = 2;

	/** File extension of saved replays. */
	public static final String FILE_EXTENSION = ".rpl.gz";

	private ReplayFormat() {
	}
}
