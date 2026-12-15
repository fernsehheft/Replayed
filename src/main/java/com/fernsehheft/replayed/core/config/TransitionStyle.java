package com.fernsehheft.replayed.core.config;

/**
 * Animations that lead into a replay (intro) and from the replay to the respawn screen (outro).
 */
public enum TransitionStyle {
	/** Hard cut. */
	NONE("none", true),
	/** Fade through black. */
	FADE("fade", true),
	/** Bright white flash. */
	FLASH("flash", true),
	/** Black bars close from the top and bottom like eyelids, then open again. */
	BLINK("blink", true),
	/** Tape rewind: time runs backwards from the death to the start of the replay. Intro only. */
	REWIND("rewind", false);

	private final String id;
	private final boolean usableAsOutro;

	TransitionStyle(String id, boolean usableAsOutro) {
		this.id = id;
		this.usableAsOutro = usableAsOutro;
	}

	/** Stable lowercase id used for translation keys. */
	public String id() {
		return id;
	}

	public boolean usableAsOutro() {
		return usableAsOutro;
	}
}
