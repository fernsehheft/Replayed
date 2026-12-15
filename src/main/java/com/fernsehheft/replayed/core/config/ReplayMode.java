package com.fernsehheft.replayed.core.config;

/** What happens on the death screen. */
public enum ReplayMode {
	/** The replay plays automatically after death; the respawn screen follows when it ends or is skipped. */
	AUTO,
	/** The respawn screen appears immediately and offers a "Rewatch Death" button. */
	BUTTON,
	/** Replays are still recorded (and can be saved) but never shown on the death screen. */
	OFF
}
