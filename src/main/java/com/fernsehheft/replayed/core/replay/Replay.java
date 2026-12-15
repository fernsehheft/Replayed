package com.fernsehheft.replayed.core.replay;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.data.WorldSnapshot;
import com.fernsehheft.replayed.core.death.DeathInfo;

import java.util.List;
import java.util.Map;

/**
 * An immutable recording of the last seconds before (and shortly after) a death.
 *
 * <p>Frames are ordered oldest first, one per client tick. The frames themselves are mutable
 * structures for performance reasons, but a replay never changes them after creation.
 *
 * @param metadata         descriptive header data
 * @param strings          string pool all frame indices refer to
 * @param entities         static information about every entity that appears in any frame, by network id
 * @param frames           recorded ticks, oldest first
 * @param death            information about the death itself
 * @param deathFrame       index of the last frame recorded before the death was detected
 * @param localPlayerId    network id of the local player inside the frames
 * @param world            blocks around the death, or {@code null} if none were captured
 *                         (for example in replays saved by older versions)
 */
public record Replay(
		ReplayMetadata metadata,
		StringPool strings,
		Map<Integer, EntityInfo> entities,
		List<TickFrame> frames,
		DeathInfo death,
		int deathFrame,
		int localPlayerId,
		WorldSnapshot world
) {
	public Replay {
		entities = Map.copyOf(entities);
		frames = List.copyOf(frames);
		if (frames.isEmpty()) {
			throw new IllegalArgumentException("A replay needs at least one frame");
		}
	}

	public int frameCount() {
		return frames.size();
	}

	public TickFrame frame(int index) {
		return frames.get(Math.max(0, Math.min(frames.size() - 1, index)));
	}

	/** Length of the replay in seconds at normal speed. */
	public double durationSeconds() {
		return frames.size() / (double) ReplayedCore.TICKS_PER_SECOND;
	}

	public EntityInfo entity(int entityId) {
		return entities.get(entityId);
	}

	/** Returns a copy of this replay with the given world snapshot. */
	public Replay withWorld(WorldSnapshot snapshot) {
		return new Replay(metadata, strings, entities, frames, death, deathFrame, localPlayerId, snapshot);
	}
}
