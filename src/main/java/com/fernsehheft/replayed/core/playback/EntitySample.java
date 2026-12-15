package com.fernsehheft.replayed.core.playback;

import com.fernsehheft.replayed.core.data.TickFrame;

/**
 * The (possibly interpolated) state of one entity at a playback position.
 *
 * <p>Mutable and meant to be reused, so sampling all entities every tick does not allocate.
 */
public final class EntitySample {
	public double x;
	public double y;
	public double z;
	public float yaw;
	public float pitch;
	public float headYaw;
	public float bodyYaw;
	public float walkPosition;
	public float walkSpeed;
	public float attackAnim;
	public float health;
	public int pose;
	public byte sharedFlags;
	public byte livingFlags;
	public int hurtTime;
	public int useTicks;
	public final int[] equipment = new int[TickFrame.EQUIPMENT_SLOT_COUNT];

	public boolean hasLivingFlag(int flag) {
		return (livingFlags & flag) != 0;
	}

	public boolean hasSharedFlag(int bit) {
		return (sharedFlags & (1 << bit)) != 0;
	}
}
