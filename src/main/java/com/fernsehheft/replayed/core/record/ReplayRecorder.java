package com.fernsehheft.replayed.core.record;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.replay.ReplayMetadata;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Loader-independent recording state machine.
 *
 * <p>The platform layer calls {@link #beginFrame} once per client tick, fills the returned frame
 * with the current world state, and calls {@link #endFrame}. When the local player dies it calls
 * {@link #onDeath}; the recorder then keeps recording for a short moment (so the replay also shows
 * the death itself), builds a {@link Replay} and hands it to the listener. Recording resumes with an
 * empty buffer once the player has respawned.
 *
 * <pre>
 *   RECORDING --onDeath--> AFTER_DEATH --(post-death ticks elapsed)--> WAITING_FOR_RESPAWN
 *       ^                       |                                            |
 *       +------onRespawn--------+--------------------onRespawn---------------+
 * </pre>
 */
public final class ReplayRecorder {
	/** Prune entity infos that have not been seen for this many ticks beyond the buffer length. */
	private static final int PRUNE_INTERVAL_TICKS = ReplayedCore.TICKS_PER_SECOND * 5;

	public enum State {
		RECORDING,
		AFTER_DEATH,
		WAITING_FOR_RESPAWN
	}

	private final StringPool strings = new StringPool();
	private final Map<Integer, TrackedEntity> entities = new HashMap<>();
	private final Consumer<Replay> listener;
	private int postDeathTicks;

	private FrameRingBuffer buffer;
	private State state = State.RECORDING;
	private long tickCounter;
	private boolean frameOpen;

	// Pending death, valid while state == AFTER_DEATH.
	private DeathInfo pendingDeath;
	private ReplayMetadata pendingMetadata;
	private int pendingLocalPlayerId;
	private int framesSinceDeath;

	private Replay lastReplay;
	/** Lets the platform add data that needs the game, for example the world snapshot. */
	private UnaryOperator<Replay> finisher = UnaryOperator.identity();

	/**
	 * @param bufferSeconds  how many seconds before a death are kept
	 * @param postDeathTicks how many ticks are recorded after the death was detected
	 * @param listener       receives every finished replay, on the thread that calls this recorder
	 */
	public ReplayRecorder(int bufferSeconds, int postDeathTicks, Consumer<Replay> listener) {
		this.postDeathTicks = Math.max(0, postDeathTicks);
		this.listener = listener;
		this.buffer = new FrameRingBuffer(capacityFor(bufferSeconds));
	}

	private int capacityFor(int bufferSeconds) {
		return Math.max(1, bufferSeconds) * ReplayedCore.TICKS_PER_SECOND + postDeathTicks;
	}

	/**
	 * Changes the buffer length and the post-death recording time. Already recorded frames are
	 * discarded. A death that is currently being recorded is finished first, so it is not lost.
	 */
	public void configure(int bufferSeconds, int postDeathTicks) {
		if (state == State.AFTER_DEATH) {
			finishDeath();
		}
		this.postDeathTicks = Math.max(0, postDeathTicks);
		int capacity = capacityFor(bufferSeconds);
		if (capacity != buffer.capacity()) {
			buffer = new FrameRingBuffer(capacity);
			entities.clear();
		}
	}

	/** Sets a step that completes every replay before it is published (default: none). */
	public void setFinisher(UnaryOperator<Replay> finisher) {
		this.finisher = finisher == null ? UnaryOperator.identity() : finisher;
	}

	public StringPool strings() {
		return strings;
	}

	public State state() {
		return state;
	}

	public FrameRingBuffer buffer() {
		return buffer;
	}

	public int trackedEntityCount() {
		return entities.size();
	}

	/** The most recent replay built from a death, or {@code null} if the player has not died yet. */
	public Replay lastReplay() {
		return lastReplay;
	}

	/** Whether frames are currently being captured (alive, or in the short window after a death). */
	public boolean isCapturing() {
		return state != State.WAITING_FOR_RESPAWN;
	}

	/**
	 * Starts a new frame for the current tick.
	 *
	 * @return the frame to fill, or {@code null} if nothing should be recorded right now
	 */
	public TickFrame beginFrame(long gameTime, String dimension) {
		if (!isCapturing()) {
			return null;
		}
		TickFrame frame = buffer.next();
		frame.gameTime = gameTime;
		frame.dimension = strings.intern(dimension);
		frameOpen = true;
		return frame;
	}

	/** Finishes the frame returned by {@link #beginFrame}. */
	public void endFrame() {
		if (!frameOpen) {
			return;
		}
		frameOpen = false;
		tickCounter++;
		if (tickCounter % PRUNE_INTERVAL_TICKS == 0) {
			pruneEntities();
		}
		if (state == State.AFTER_DEATH) {
			framesSinceDeath++;
			if (framesSinceDeath >= postDeathTicks) {
				finishDeath();
			}
		}
	}

	/** Whether static info for this entity is already known (and still belongs to the same entity). */
	public boolean isKnown(int entityId, UUID uuid) {
		TrackedEntity tracked = entities.get(entityId);
		return tracked != null && tracked.info.uuid().equals(uuid);
	}

	/** Stores static info for an entity seen for the first time. */
	public void register(EntityInfo info) {
		entities.put(info.entityId(), new TrackedEntity(info, tickCounter));
	}

	/** Marks an entity as seen in the current frame, so its info is not pruned. */
	public void markSeen(int entityId) {
		TrackedEntity tracked = entities.get(entityId);
		if (tracked != null) {
			tracked.lastSeenTick = tickCounter;
		}
	}

	/**
	 * Reports the death of the local player. Further calls are ignored until {@link #onRespawn()}.
	 *
	 * @param localPlayerId network id of the local player
	 */
	public void onDeath(DeathInfo death, ReplayMetadata metadata, int localPlayerId) {
		if (state != State.RECORDING) {
			return;
		}
		pendingDeath = death;
		pendingMetadata = metadata;
		pendingLocalPlayerId = localPlayerId;
		framesSinceDeath = 0;
		state = State.AFTER_DEATH;
		if (postDeathTicks == 0) {
			finishDeath();
		}
	}

	/** Reports that the local player is alive again after a death. Starts a fresh recording. */
	public void onRespawn() {
		if (state == State.AFTER_DEATH) {
			finishDeath();
		}
		if (state == State.WAITING_FOR_RESPAWN) {
			buffer.clear();
			entities.clear();
			state = State.RECORDING;
		}
	}

	/** Discards everything, for example when leaving a world. */
	public void reset() {
		buffer.clear();
		entities.clear();
		pendingDeath = null;
		pendingMetadata = null;
		frameOpen = false;
		state = State.RECORDING;
	}

	private void finishDeath() {
		state = State.WAITING_FOR_RESPAWN;
		DeathInfo death = pendingDeath;
		ReplayMetadata metadata = pendingMetadata;
		pendingDeath = null;
		pendingMetadata = null;
		if (buffer.isEmpty() || death == null) {
			return;
		}
		Replay replay = buildReplay(death, metadata, pendingLocalPlayerId, framesSinceDeath);
		if (replay != null) {
			replay = finisher.apply(replay);
			lastReplay = replay;
			listener.accept(replay);
		}
	}

	/**
	 * Copies the buffer into a {@link Replay}. Only the frames recorded in the dimension the player
	 * died in, without interruption, are kept: entities and positions from another dimension cannot
	 * be shown in the world the player is looking at.
	 */
	private Replay buildReplay(DeathInfo death, ReplayMetadata metadata, int localPlayerId, int framesAfterDeath) {
		List<TickFrame> all = buffer.snapshot();
		int deathIndex = Math.max(0, all.size() - 1 - framesAfterDeath);
		int deathDimension = all.get(deathIndex).dimension;

		int start = deathIndex;
		while (start > 0 && all.get(start - 1).dimension == deathDimension) {
			start--;
		}
		int end = deathIndex;
		while (end < all.size() - 1 && all.get(end + 1).dimension == deathDimension) {
			end++;
		}
		List<TickFrame> frames = new ArrayList<>(all.subList(start, end + 1));

		Set<Integer> referenced = new HashSet<>();
		for (TickFrame frame : frames) {
			for (int i = 0; i < frame.count; i++) {
				referenced.add(frame.entityId[i]);
			}
		}
		Map<Integer, EntityInfo> infos = new HashMap<>();
		for (Integer id : referenced) {
			TrackedEntity tracked = entities.get(id);
			if (tracked != null) {
				infos.put(id, tracked.info);
			}
		}
		return new Replay(metadata, StringPool.of(strings.values()), infos, frames, death, deathIndex - start, localPlayerId, null);
	}

	private void pruneEntities() {
		long threshold = tickCounter - buffer.capacity() - PRUNE_INTERVAL_TICKS;
		Iterator<TrackedEntity> iterator = entities.values().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().lastSeenTick < threshold) {
				iterator.remove();
			}
		}
	}

	private static final class TrackedEntity {
		final EntityInfo info;
		long lastSeenTick;

		TrackedEntity(EntityInfo info, long lastSeenTick) {
			this.info = info;
			this.lastSeenTick = lastSeenTick;
		}
	}
}
