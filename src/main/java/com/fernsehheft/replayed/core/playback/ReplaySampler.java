package com.fernsehheft.replayed.core.playback;

import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.util.ReplayMath;

/**
 * Reads entity states out of a {@link Replay} at fractional playback positions.
 *
 * <p>Continuous values (position, rotation, animation progress) are interpolated between the two
 * neighbouring frames. Discrete values (pose, flags, equipment) are taken from the earlier frame.
 */
public final class ReplaySampler {
	private ReplaySampler() {
	}

	/**
	 * Samples an entity at the given playback position.
	 *
	 * @return {@code false} if the entity does not exist at that position (in which case {@code out}
	 * is left untouched)
	 */
	public static boolean sample(Replay replay, int entityId, double position, EntitySample out) {
		int index = (int) Math.floor(position);
		TickFrame from = replay.frame(index);
		int fromSlot = from.slotOf(entityId);
		if (fromSlot < 0) {
			return false;
		}
		float delta = (float) (position - index);
		TickFrame to = replay.frame(index + 1);
		int toSlot = delta > 0.0F ? to.slotOf(entityId) : -1;
		if (toSlot < 0) {
			// No next frame for this entity: hold the last known state.
			to = from;
			toSlot = fromSlot;
			delta = 0.0F;
		}

		out.x = ReplayMath.lerp(delta, from.x[fromSlot], to.x[toSlot]);
		out.y = ReplayMath.lerp(delta, from.y[fromSlot], to.y[toSlot]);
		out.z = ReplayMath.lerp(delta, from.z[fromSlot], to.z[toSlot]);
		out.yaw = ReplayMath.lerpDegrees(delta, from.yaw[fromSlot], to.yaw[toSlot]);
		out.pitch = ReplayMath.lerp(delta, from.pitch[fromSlot], to.pitch[toSlot]);
		out.headYaw = ReplayMath.lerpDegrees(delta, from.headYaw[fromSlot], to.headYaw[toSlot]);
		out.bodyYaw = ReplayMath.lerpDegrees(delta, from.bodyYaw[fromSlot], to.bodyYaw[toSlot]);
		out.walkPosition = ReplayMath.lerp(delta, from.walkPosition[fromSlot], to.walkPosition[toSlot]);
		out.walkSpeed = ReplayMath.lerp(delta, from.walkSpeed[fromSlot], to.walkSpeed[toSlot]);
		out.attackAnim = ReplayMath.lerp(delta, from.attackAnim[fromSlot], to.attackAnim[toSlot]);
		out.health = ReplayMath.lerp(delta, from.health[fromSlot], to.health[toSlot]);

		out.pose = from.pose[fromSlot];
		out.sharedFlags = from.sharedFlags[fromSlot];
		out.livingFlags = from.livingFlags[fromSlot];
		out.hurtTime = from.hurtTime[fromSlot];
		out.useTicks = from.useTicks[fromSlot];
		for (int i = 0; i < TickFrame.EQUIPMENT_SLOT_COUNT; i++) {
			out.equipment[i] = from.equipment(fromSlot, i);
		}
		return true;
	}
}
