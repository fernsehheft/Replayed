package com.fernsehheft.replayed.core.camera;

/**
 * Over-the-shoulder camera behind the killer, looking at the victim. Shows the death from the
 * attacker's point of view while keeping both in frame.
 */
public final class KillerCamera {
	/** Distance behind the killer's eyes. */
	private static final double BACK = 3.0;
	/** Sideways offset so the killer does not block the view. */
	private static final double SIDE = 0.9;
	/** Height above the killer's eyes. */
	private static final double UP = 0.6;
	/** How far the look-at point is moved from the killer towards the victim. */
	private static final double FOCUS_ON_VICTIM = 0.7;

	private final CameraSmoother smoother = new CameraSmoother(0.35F, 0.35F);
	private final CameraPose target = new CameraPose();

	public void reset() {
		smoother.reset();
	}

	/** Places the camera behind the killer (at {@code killer*}) facing the victim (at {@code victim*}). */
	public void update(double killerX, double killerY, double killerZ, double victimX, double victimY, double victimZ,
			CameraPose out) {
		double dx = killerX - victimX;
		double dz = killerZ - victimZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0E-3) {
			dx = 0.0;
			dz = 1.0;
		} else {
			dx /= length;
			dz /= length;
		}
		// Right-hand vector of the direction victim -> killer, rotated 90 degrees around Y.
		double rightX = -dz;
		double rightZ = dx;

		target.x = killerX + dx * BACK + rightX * SIDE;
		target.y = killerY + UP;
		target.z = killerZ + dz * BACK + rightZ * SIDE;
		CameraMath.lookAt(target,
				killerX + (victimX - killerX) * FOCUS_ON_VICTIM,
				killerY + (victimY - killerY) * FOCUS_ON_VICTIM,
				killerZ + (victimZ - killerZ) * FOCUS_ON_VICTIM);
		smoother.apply(target, out);
	}
}
