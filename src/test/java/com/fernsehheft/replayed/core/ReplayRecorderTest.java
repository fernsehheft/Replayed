package com.fernsehheft.replayed.core;

import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.EntityKind;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.replay.ReplayFormat;
import com.fernsehheft.replayed.core.replay.ReplayMetadata;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayRecorderTest {
	private static final int PLAYER = 1;
	private static final UUID PLAYER_UUID = UUID.randomUUID();

	private final List<Replay> replays = new ArrayList<>();
	private final ReplayRecorder recorder = new ReplayRecorder(1, 5, replays::add);
	private long time;

	@Test
	void buildsReplayAfterThePostDeathTicks() {
		record(30, "minecraft:overworld");
		recorder.onDeath(death("minecraft:overworld"), metadata(), PLAYER);
		record(4, "minecraft:overworld");
		assertTrue(replays.isEmpty(), "still recording the moment after death");

		record(1, "minecraft:overworld");
		assertEquals(1, replays.size());
		Replay replay = replays.get(0);
		// 1 second (20 frames) + 5 post-death frames fit into the buffer.
		assertEquals(25, replay.frameCount());
		assertEquals(19, replay.deathFrame());
		assertNotNull(replay.entity(PLAYER));
		assertEquals(ReplayRecorder.State.WAITING_FOR_RESPAWN, recorder.state());
	}

	@Test
	void stopsRecordingUntilRespawnAndThenStartsFresh() {
		record(10, "minecraft:overworld");
		recorder.onDeath(death("minecraft:overworld"), metadata(), PLAYER);
		record(5, "minecraft:overworld");
		int sizeAfterDeath = recorder.buffer().size();
		record(10, "minecraft:overworld");
		assertEquals(sizeAfterDeath, recorder.buffer().size(), "nothing is recorded while waiting");

		recorder.onRespawn();
		assertEquals(0, recorder.buffer().size());
		record(3, "minecraft:overworld");
		assertEquals(3, recorder.buffer().size());
	}

	@Test
	void secondDeathReportIsIgnored() {
		record(10, "minecraft:overworld");
		recorder.onDeath(death("minecraft:overworld"), metadata(), PLAYER);
		recorder.onDeath(death("minecraft:overworld"), metadata(), PLAYER);
		record(10, "minecraft:overworld");
		assertEquals(1, replays.size());
	}

	@Test
	void respawnDuringPostDeathWindowStillProducesReplay() {
		record(10, "minecraft:overworld");
		recorder.onDeath(death("minecraft:overworld"), metadata(), PLAYER);
		record(2, "minecraft:overworld");
		recorder.onRespawn();
		assertEquals(1, replays.size());
		assertEquals(ReplayRecorder.State.RECORDING, recorder.state());
	}

	@Test
	void replayOnlyContainsTheDimensionOfTheDeath() {
		record(8, "minecraft:overworld");
		record(10, "minecraft:the_nether");
		recorder.onDeath(death("minecraft:the_nether"), metadata(), PLAYER);
		record(5, "minecraft:the_nether");
		Replay replay = replays.get(0);
		assertEquals(15, replay.frameCount());
		for (TickFrame frame : replay.frames()) {
			assertEquals("minecraft:the_nether", replay.strings().get(frame.dimension));
		}
	}

	private void record(int ticks, String dimension) {
		for (int i = 0; i < ticks; i++) {
			TickFrame frame = recorder.beginFrame(time++, dimension);
			if (frame == null) {
				continue;
			}
			if (!recorder.isKnown(PLAYER, PLAYER_UUID)) {
				recorder.register(new EntityInfo(PLAYER, PLAYER_UUID, EntityKind.LOCAL_PLAYER,
						"minecraft:player", "Tester", null, null));
			}
			recorder.markSeen(PLAYER);
			int slot = frame.addEntity(PLAYER);
			frame.x[slot] = time;
			recorder.endFrame();
		}
	}

	private static DeathInfo death(String dimension) {
		return new DeathInfo("Tester died", "minecraft:generic_kill", DeathCause.KILL_COMMAND,
				-1, -1, null, null, 0, 0, 0, dimension, 0L);
	}

	private static ReplayMetadata metadata() {
		return new ReplayMetadata(ReplayFormat.CURRENT_VERSION, "test", "1.21.11", 0, "world", "Tester", PLAYER_UUID, 0L);
	}
}
