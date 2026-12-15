package com.fernsehheft.replayed.core.camera;

/** Camera perspectives available during playback. */
public enum CameraMode {
	/** From the recorded player's eyes. */
	FIRST_PERSON("first_person"),
	/** Behind the recorded player. */
	CHASE("chase"),
	/** Follows the entity that dealt the final damage; falls back to {@link #CHASE} without a killer. */
	KILLER("killer"),
	/** Slowly circles around the death location. */
	ORBIT("orbit");

	private final String id;

	CameraMode(String id) {
		this.id = id;
	}

	/** Stable lowercase id used in config files and translation keys. */
	public String id() {
		return id;
	}

	public CameraMode next() {
		CameraMode[] values = values();
		return values[(ordinal() + 1) % values.length];
	}

	public static CameraMode byId(String id) {
		for (CameraMode mode : values()) {
			if (mode.id.equalsIgnoreCase(id) || mode.name().equalsIgnoreCase(id)) {
				return mode;
			}
		}
		return CHASE;
	}
}
