package com.fernsehheft.replayed.core.camera;

/** Mutable camera position and rotation, in Minecraft's coordinate and angle conventions. */
public final class CameraPose {
	public double x;
	public double y;
	public double z;
	/** Yaw in degrees; 0 looks towards +Z (south), 90 towards -X (west). */
	public float yaw;
	/** Pitch in degrees; positive values look down. */
	public float pitch;

	public void set(double x, double y, double z, float yaw, float pitch) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	public void copyFrom(CameraPose other) {
		set(other.x, other.y, other.z, other.yaw, other.pitch);
	}
}
