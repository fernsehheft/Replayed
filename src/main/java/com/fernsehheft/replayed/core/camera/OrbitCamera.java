package com.fernsehheft.replayed.core.camera;

/**
 * Slowly circles around a fixed point, usually the death location.
 *
 * <p>The angle is derived from the playback position, not from wall clock time: pausing stops the
 * orbit and scrubbing moves it consistently.
 */
public final class OrbitCamera {
	private static final double RADIUS = 6.0;
	private static final double HEIGHT = 3.0;
	/** Degrees per replay tick (one full circle every 15 seconds of replay). */
	private static final double DEGREES_PER_TICK = 1.2;

	/**
	 * @param centerX      point to circle around (feet level)
	 * @param centerY      point to circle around (feet level)
	 * @param centerZ      point to circle around (feet level)
	 * @param playbackTime playback position in ticks
	 */
	public void update(double centerX, double centerY, double centerZ, double playbackTime, CameraPose out) {
		double angle = Math.toRadians(playbackTime * DEGREES_PER_TICK);
		out.x = centerX + Math.sin(angle) * RADIUS;
		out.y = centerY + HEIGHT;
		out.z = centerZ + Math.cos(angle) * RADIUS;
		CameraMath.lookAt(out, centerX, centerY + 1.0, centerZ);
	}

	public double radius() {
		return RADIUS;
	}
}
