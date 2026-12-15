package com.fernsehheft.replayed.core.camera;

import com.fernsehheft.replayed.core.util.ReplayMath;

/** Geometry helpers for replay cameras, using Minecraft's yaw/pitch conventions. */
public final class CameraMath {
	private CameraMath() {
	}

	/** X component of the unit view vector for the given yaw and pitch (degrees). */
	public static double forwardX(float yaw, float pitch) {
		return -Math.sin(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch));
	}

	/** Y component of the unit view vector for the given pitch (degrees). */
	public static double forwardY(float pitch) {
		return -Math.sin(Math.toRadians(pitch));
	}

	/** Z component of the unit view vector for the given yaw and pitch (degrees). */
	public static double forwardZ(float yaw, float pitch) {
		return Math.cos(Math.toRadians(yaw)) * Math.cos(Math.toRadians(pitch));
	}

	/** Rotates {@code pose} so it looks from its own position at the given target point. */
	public static void lookAt(CameraPose pose, double targetX, double targetY, double targetZ) {
		double dx = targetX - pose.x;
		double dy = targetY - pose.y;
		double dz = targetZ - pose.z;
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal < 1.0E-6 && Math.abs(dy) < 1.0E-6) {
			return;
		}
		pose.yaw = ReplayMath.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F);
		pose.pitch = ReplayMath.clamp((float) -Math.toDegrees(Math.atan2(dy, horizontal)), -90.0F, 90.0F);
	}
}
