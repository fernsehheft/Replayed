package com.fernsehheft.replayed.core;

/**
 * Loader-independent constants shared by every platform implementation.
 *
 * <p>Everything inside the {@code core} package must stay free of mod loader imports so it can be
 * reused unchanged by future NeoForge and Forge ports.
 */
public final class ReplayedCore {
	/** Mod id, identical on every loader. */
	public static final String MOD_ID = "replayed";

	/** Human-readable mod name. */
	public static final String MOD_NAME = "Replayed";

	/** Minecraft simulates 20 ticks per second; frames are recorded once per client tick. */
	public static final int TICKS_PER_SECOND = 20;

	private ReplayedCore() {
	}
}
