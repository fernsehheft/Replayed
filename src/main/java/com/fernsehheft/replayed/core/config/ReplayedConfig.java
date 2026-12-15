package com.fernsehheft.replayed.core.config;

import com.fernsehheft.replayed.core.camera.CameraMode;

/**
 * User settings. Plain fields with defaults so the object can be serialized to JSON as-is.
 *
 * <p>Loading, saving and the config screen are platform concerns; this class only defines the
 * settings and their valid ranges.
 */
public final class ReplayedConfig {
	public static final int MIN_BUFFER_SECONDS = 5;
	public static final int MAX_BUFFER_SECONDS = 60;
	public static final int MIN_ENTITY_RADIUS = 8;
	public static final int MAX_ENTITY_RADIUS = 96;
	/** Transition lengths are stored in ticks (1/20 s). */
	public static final int MIN_TRANSITION_TICKS = 5;
	public static final int MAX_TRANSITION_TICKS = 80;
	public static final int MAX_START_DELAY_TICKS = 60;

	// Death screen and sequence -----------------------------------------------------------------

	/** Death screen behaviour. */
	public ReplayMode replayMode = ReplayMode.AUTO;
	/** Animation between the death and the replay. */
	public TransitionStyle introAnimation = TransitionStyle.REWIND;
	/** Length of the intro animation in ticks. */
	public int introTicks = 30;
	/** Animation between the end of the replay and the respawn screen. */
	public TransitionStyle outroAnimation = TransitionStyle.FADE;
	/** Length of the outro animation in ticks. */
	public int outroTicks = 24;
	/**
	 * Ticks after the death before the replay starts. They are also recorded, so the replay shows
	 * the moment of death itself.
	 */
	public int postDeathTicks = 20;

	// Overlay -----------------------------------------------------------------------------------

	/** Letterbox bars at the top and bottom while the replay plays. */
	public boolean cinematicBars = true;
	/** Show the vanilla death message during the replay. */
	public boolean showDeathMessage = true;
	/** Show the playback time in the bottom right corner. */
	public boolean showTime = true;

	// Recording ---------------------------------------------------------------------------------

	/** Seconds of gameplay kept before a death. */
	public int bufferSeconds = 15;
	/** Entities within this many blocks of the player are recorded. */
	public int entityRadius = 32;
	/** Record dropped items and experience orbs. */
	public boolean recordItems = true;

	// Playback ----------------------------------------------------------------------------------

	/** Camera a replay starts with. */
	public CameraMode defaultCamera = CameraMode.CHASE;
	/** Save every death replay to disk automatically. */
	public boolean autoSave = false;

	/** Clamps all values into their valid ranges and replaces missing values with defaults. */
	public ReplayedConfig sanitize() {
		bufferSeconds = clamp(bufferSeconds, MIN_BUFFER_SECONDS, MAX_BUFFER_SECONDS);
		entityRadius = clamp(entityRadius, MIN_ENTITY_RADIUS, MAX_ENTITY_RADIUS);
		postDeathTicks = clamp(postDeathTicks, 0, MAX_START_DELAY_TICKS);
		introTicks = clamp(introTicks, MIN_TRANSITION_TICKS, MAX_TRANSITION_TICKS);
		outroTicks = clamp(outroTicks, MIN_TRANSITION_TICKS, MAX_TRANSITION_TICKS);
		if (replayMode == null) {
			replayMode = ReplayMode.AUTO;
		}
		if (introAnimation == null) {
			introAnimation = TransitionStyle.REWIND;
		}
		if (outroAnimation == null || !outroAnimation.usableAsOutro()) {
			outroAnimation = TransitionStyle.FADE;
		}
		if (defaultCamera == null) {
			defaultCamera = CameraMode.CHASE;
		}
		return this;
	}

	public ReplayedConfig copy() {
		ReplayedConfig copy = new ReplayedConfig();
		copy.replayMode = replayMode;
		copy.introAnimation = introAnimation;
		copy.introTicks = introTicks;
		copy.outroAnimation = outroAnimation;
		copy.outroTicks = outroTicks;
		copy.postDeathTicks = postDeathTicks;
		copy.cinematicBars = cinematicBars;
		copy.showDeathMessage = showDeathMessage;
		copy.showTime = showTime;
		copy.bufferSeconds = bufferSeconds;
		copy.entityRadius = entityRadius;
		copy.recordItems = recordItems;
		copy.defaultCamera = defaultCamera;
		copy.autoSave = autoSave;
		return copy;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
