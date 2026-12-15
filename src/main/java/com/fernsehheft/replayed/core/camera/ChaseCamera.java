package com.fernsehheft.replayed.core.camera;

import com.fernsehheft.replayed.core.util.ReplayMath;

/**
 * Third-person camera that stays behind a target and smoothly follows its view direction.
 *
 * <p>The camera only computes where it would like to be. The platform layer shortens the distance
 * afterwards if a block is in the way (see {@link #desiredDistance()}).
 */
public final class ChaseCamera {
	/** Distance behind the target in blocks. */
	private static final double DISTANCE = 4.0;
	/** Extra pitch so the camera looks slightly down on the target. */
	private static final float PITCH_OFFSET = 15.0F;
	/** Fraction of the remaining yaw difference the camera catches up per tick. */
	private static final float YAW_SMOOTHING = 0.35F;

	private float smoothedYaw;
	private boolean initialized;

	/** Forgets the smoothing state, for example after a jump in the timeline. */
	public void reset() {
		initialized = false;
	}

	public double desiredDistance() {
		return DISTANCE;
	}

	/**
	 * Computes the camera pose for one tick.
	 *
	 * @param eyeX   target eye position
	 * @param eyeY   target eye position
	 * @param eyeZ   target eye position
	 * @param yaw    target view yaw
	 * @param pitch  target view pitch
	 * @param out    receives the camera pose at the full distance
	 */
	public void update(double eyeX, double eyeY, double eyeZ, float yaw, float pitch, CameraPose out) {
		if (!initialized) {
			smoothedYaw = yaw;
			initialized = true;
		} else {
			smoothedYaw = ReplayMath.lerpDegrees(YAW_SMOOTHING, smoothedYaw, yaw);
		}
		float cameraPitch = ReplayMath.clamp(pitch * 0.5F + PITCH_OFFSET, -60.0F, 75.0F);
		out.x = eyeX - CameraMath.forwardX(smoothedYaw, cameraPitch) * DISTANCE;
		out.y = eyeY - CameraMath.forwardY(cameraPitch) * DISTANCE;
		out.z = eyeZ - CameraMath.forwardZ(smoothedYaw, cameraPitch) * DISTANCE;
		CameraMath.lookAt(out, eyeX, eyeY, eyeZ);
	}
}
