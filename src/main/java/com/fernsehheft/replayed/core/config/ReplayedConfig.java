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

	/** Seconds of gameplay kept before a death. */
	public int bufferSeconds = 15;
	/** Death screen behaviour. */
	public ReplayMode replayMode = ReplayMode.AUTO;
	/** Camera a replay starts with. */
	public CameraMode defaultCamera = CameraMode.CHASE;
	/** Save every death replay to disk automatically. */
	public boolean autoSave = false;
	/** Entities within this many blocks of the player are recorded. */
	public int entityRadius = 32;
	/** Record dropped items and experience orbs. */
	public boolean recordItems = true;
	/** Ticks recorded after the death, so the replay shows the moment of death itself. */
	public int postDeathTicks = 20;

	/** Clamps all values into their valid ranges and replaces missing values with defaults. */
	public ReplayedConfig sanitize() {
		bufferSeconds = Math.max(MIN_BUFFER_SECONDS, Math.min(MAX_BUFFER_SECONDS, bufferSeconds));
		entityRadius = Math.max(MIN_ENTITY_RADIUS, Math.min(MAX_ENTITY_RADIUS, entityRadius));
		postDeathTicks = Math.max(0, Math.min(60, postDeathTicks));
		if (replayMode == null) {
			replayMode = ReplayMode.AUTO;
		}
		if (defaultCamera == null) {
			defaultCamera = CameraMode.CHASE;
		}
		return this;
	}
}
