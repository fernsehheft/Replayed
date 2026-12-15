package com.fernsehheft.replayed.core;

import com.fernsehheft.replayed.core.camera.CameraMath;
import com.fernsehheft.replayed.core.camera.CameraPose;
import com.fernsehheft.replayed.core.camera.KillerCamera;
import com.fernsehheft.replayed.core.camera.OrbitCamera;
import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.EntityKind;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.playback.EntitySample;
import com.fernsehheft.replayed.core.playback.PlaybackTimeline;
import com.fernsehheft.replayed.core.playback.ReplaySampler;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.replay.ReplayMetadata;
import com.fernsehheft.replayed.core.util.ReplayMath;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaybackTest {
	@Test
	void timelineRespectsSpeedPauseAndEnd() {
		PlaybackTimeline timeline = new PlaybackTimeline(5);
		timeline.setSpeed(0.5F);
		timeline.tick();
		assertEquals(0.5, timeline.position(), 1.0E-9);
		timeline.togglePaused();
		timeline.tick();
		assertEquals(0.5, timeline.position(), 1.0E-9);
		timeline.togglePaused();
		timeline.setSpeed(2.0F);
		for (int i = 0; i < 10; i++) {
			timeline.tick();
		}
		assertTrue(timeline.isFinished());
		assertEquals(4.0, timeline.position(), 1.0E-9);
		timeline.restart();
		assertEquals(0.0, timeline.position(), 1.0E-9);
		assertFalse(timeline.isFinished());
	}

	@Test
	void speedCyclesThroughAllSteps() {
		PlaybackTimeline timeline = new PlaybackTimeline(2);
		timeline.cycleSpeed();
		assertEquals(2.0F, timeline.speed());
		timeline.cycleSpeed();
		assertEquals(0.25F, timeline.speed());
	}

	@Test
	void speedStepsStopAtTheEnds() {
		PlaybackTimeline timeline = new PlaybackTimeline(2);
		timeline.stepSpeed(1);
		assertEquals(2.0F, timeline.speed());
		timeline.stepSpeed(1);
		assertEquals(2.0F, timeline.speed());
		timeline.stepSpeed(-1);
		timeline.stepSpeed(-1);
		timeline.stepSpeed(-1);
		timeline.stepSpeed(-1);
		assertEquals(0.25F, timeline.speed());
	}

	@Test
	void orbitAndKillerCamerasLookAtTheirSubject() {
		CameraPose pose = new CameraPose();
		new OrbitCamera().update(0, 0, 0, 0, pose);
		assertEquals(0.0, pose.x, 1.0E-9);
		assertEquals(6.0, pose.z, 1.0E-9);
		assertEquals(180.0F, Math.abs(pose.yaw), 1.0E-3F, "orbit camera on +Z looks back towards -Z");

		// Killer east of the victim: camera further east, looking west (yaw 90).
		new KillerCamera().update(10, 0, 0, 0, 0, 0, pose);
		assertTrue(pose.x > 10.0);
		assertEquals(90.0F, pose.yaw, 15.0F);
	}

	@Test
	void samplerInterpolatesPositionAndAngleAlongShortestPath() {
		TickFrame a = new TickFrame();
		int slotA = a.addEntity(5);
		a.x[slotA] = 0.0;
		a.yaw[slotA] = 170.0F;
		TickFrame b = new TickFrame();
		int slotB = b.addEntity(5);
		b.x[slotB] = 10.0;
		b.yaw[slotB] = -170.0F;
		Replay replay = replay(List.of(a, b));

		EntitySample sample = new EntitySample();
		assertTrue(ReplaySampler.sample(replay, 5, 0.5, sample));
		assertEquals(5.0, sample.x, 1.0E-9);
		assertEquals(0.0F, ReplayMath.wrapDegrees(sample.yaw - 180.0F), 1.0E-3F);
		assertFalse(ReplaySampler.sample(replay, 6, 0.5, sample));
	}

	@Test
	void lookAtUsesMinecraftAngles() {
		CameraPose pose = new CameraPose();
		CameraMath.lookAt(pose, 0, 0, 10);
		assertEquals(0.0F, pose.yaw, 1.0E-3F, "looking towards +Z is yaw 0");
		CameraMath.lookAt(pose, -10, 0, 0);
		assertEquals(90.0F, pose.yaw, 1.0E-3F, "looking towards -X is yaw 90");
		CameraMath.lookAt(pose, 0, -10, 0);
		assertEquals(90.0F, pose.pitch, 1.0E-3F, "looking down is positive pitch");
	}

	@Test
	void deathCausesAreClassified() {
		assertEquals(DeathCause.LAVA, DeathCause.classify("minecraft:lava", false, false));
		assertEquals(DeathCause.FALL, DeathCause.classify("minecraft:fall", false, false));
		assertEquals(DeathCause.VOID, DeathCause.classify("minecraft:out_of_world", false, false));
		assertEquals(DeathCause.KILL_COMMAND, DeathCause.classify("minecraft:generic_kill", false, false));
		assertEquals(DeathCause.MOB, DeathCause.classify("minecraft:mob_attack", false, true));
		assertEquals(DeathCause.PLAYER, DeathCause.classify("minecraft:player_attack", true, true));
		assertEquals(DeathCause.PLAYER, DeathCause.classify("minecraft:arrow", true, true));
		assertEquals(DeathCause.PROJECTILE, DeathCause.classify("minecraft:arrow", false, true));
		assertEquals(DeathCause.STARVATION, DeathCause.classify("minecraft:starve", false, false));
		assertEquals(DeathCause.OTHER, DeathCause.classify(null, false, false));
	}

	private static Replay replay(List<TickFrame> frames) {
		UUID uuid = UUID.randomUUID();
		return new Replay(
				new ReplayMetadata(1, "test", "1.21.11", 0, "world", "Tester", uuid, 0L),
				new StringPool(),
				Map.of(5, new EntityInfo(5, uuid, EntityKind.LOCAL_PLAYER, "minecraft:player", "Tester", null, null)),
				frames,
				new DeathInfo("Tester died", null, DeathCause.OTHER, -1, -1, null, null, 0, 0, 0, "minecraft:overworld", 0L),
				frames.size() - 1,
				5,
				null);
	}
}
