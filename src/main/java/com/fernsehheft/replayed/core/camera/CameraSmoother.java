package com.fernsehheft.replayed.core.camera;

import com.fernsehheft.replayed.core.util.ReplayMath;

/**
 * Exponential smoothing for camera poses, so cameras that follow fast or jittery subjects (mobs
 * turning their heads, projectiles) glide instead of jumping.
 */
public final class CameraSmoother {
	private final float positionFactor;
	private final float rotationFactor;
	private final CameraPose current = new CameraPose();
	private boolean initialized;

	/**
	 * @param positionFactor fraction of the remaining distance covered per tick (1 = no smoothing)
	 * @param rotationFactor fraction of the remaining rotation covered per tick (1 = no smoothing)
	 */
	public CameraSmoother(float positionFactor, float rotationFactor) {
		this.positionFactor = positionFactor;
		this.rotationFactor = rotationFactor;
	}

	public void reset() {
		initialized = false;
	}

	/** Moves the smoothed pose towards {@code target} and writes the result into {@code out}. */
	public void apply(CameraPose target, CameraPose out) {
		if (!initialized) {
			current.copyFrom(target);
			initialized = true;
		} else {
			current.x = ReplayMath.lerp(positionFactor, current.x, target.x);
			current.y = ReplayMath.lerp(positionFactor, current.y, target.y);
			current.z = ReplayMath.lerp(positionFactor, current.z, target.z);
			current.yaw = ReplayMath.lerpDegrees(rotationFactor, current.yaw, target.yaw);
			current.pitch = ReplayMath.lerp(rotationFactor, current.pitch, target.pitch);
		}
		out.copyFrom(current);
	}
}
