package com.fernsehheft.replayed.core.util;

/**
 * Small math helpers used by playback and camera code.
 *
 * <p>Minecraft has equivalents in {@code Mth}, but keeping our own copies keeps the core package
 * independent of Minecraft classes.
 */
public final class ReplayMath {
	private ReplayMath() {
	}

	public static double lerp(double delta, double from, double to) {
		return from + (to - from) * delta;
	}

	public static float lerp(float delta, float from, float to) {
		return from + (to - from) * delta;
	}

	/** Wraps an angle in degrees into the range [-180, 180). */
	public static float wrapDegrees(float degrees) {
		float wrapped = degrees % 360.0F;
		if (wrapped >= 180.0F) {
			wrapped -= 360.0F;
		}
		if (wrapped < -180.0F) {
			wrapped += 360.0F;
		}
		return wrapped;
	}

	/**
	 * Interpolates between two angles along the shortest path, so that turning from 170 to -170
	 * degrees rotates 20 degrees instead of 340.
	 */
	public static float lerpDegrees(float delta, float from, float to) {
		return from + wrapDegrees(to - from) * delta;
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}

	public static float clamp(float value, float min, float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}
}
