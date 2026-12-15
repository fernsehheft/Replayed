package com.fernsehheft.replayed.gametest;

import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.DeathScreen;
import org.lwjgl.glfw.GLFW;

import java.util.EnumSet;
import java.util.Set;

/**
 * Dies in many different ways inside a real client and checks that a replay is recorded and starts
 * automatically every time, then respawns through the normal death screen.
 */
public class DeathReplayClientGameTest implements FabricClientGameTest {
	/** Generous upper bound for slow deaths such as burning in lava. */
	private static final int DEATH_TIMEOUT_TICKS = 20 * 30;

	private int nextX;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getClientWorld().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("difficulty normal");

			dieAndCheck(context, server, "kill", Set.of(DeathCause.KILL_COMMAND), false,
					"kill @p");
			dieAndCheck(context, server, "lava", Set.of(DeathCause.LAVA, DeathCause.FIRE), false,
					"execute at @p run setblock ~ ~ ~ lava");
			dieAndCheck(context, server, "fall", Set.of(DeathCause.FALL), false,
					"execute at @p run tp @p ~ ~60 ~");
			dieAndCheck(context, server, "void", Set.of(DeathCause.VOID), false,
					"execute at @p run tp @p ~ -100 ~");
			dieAndCheck(context, server, "mob", Set.of(DeathCause.MOB), true,
					"execute at @p run summon zombie ~3 ~ ~ {NoAI:1b}",
					"WAIT",
					"execute as @p run damage @s 1000 minecraft:mob_attack by @e[type=zombie,limit=1,sort=nearest]");
			dieAndCheck(context, server, "projectile", Set.of(DeathCause.PROJECTILE, DeathCause.MOB), true,
					"execute at @p run summon skeleton ~-4 ~ ~2 {NoAI:1b}",
					"WAIT",
					"execute as @p run damage @s 1000 minecraft:arrow by @e[type=skeleton,limit=1,sort=nearest]");
			dieAndCheck(context, server, "explosion", EnumSet.of(DeathCause.EXPLOSION), false,
					"execute at @p run summon tnt ~1 ~ ~ {fuse:30}",
					"execute at @p run summon tnt ~-1 ~ ~ {fuse:30}",
					"execute at @p run summon tnt ~ ~ ~1 {fuse:30}",
					"execute at @p run summon tnt ~ ~ ~-1 {fuse:30}");
		}
	}

	/**
	 * Moves the player to a fresh spot, records a few seconds, runs the given commands, and checks
	 * that the resulting death produces a replay that starts automatically.
	 */
	private void dieAndCheck(ClientGameTestContext context, TestServerContext server, String name,
			Set<DeathCause> expectedCauses, boolean expectKiller, String... commands) {
		nextX += 64;
		server.runCommand("tp @p " + nextX + " -60 0 0 0");
		server.runCommand("kill @e[type=!player]");
		context.waitTicks(60);

		Replay before = context.computeOnClient(client -> ReplayedFabricClient.get().recorder().lastReplay());
		for (String command : commands) {
			if (command.equals("WAIT")) {
				context.waitTicks(40);
			} else {
				server.runCommand(command);
			}
		}

		context.waitFor(client -> ReplayedFabricClient.get().recorder().lastReplay() != before, DEATH_TIMEOUT_TICKS);
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(25);
		context.takeScreenshot("replay-" + name);

		// Look at the moment of death as well: that is where killers and projectiles are visible.
		context.runOnClient(client -> {
			var session = ReplayedFabricClient.get().controller().session();
			session.seek(Math.max(0, session.replay().deathFrame() - 3));
			session.timeline().setPaused(true);
		});
		context.waitTicks(5);
		context.takeScreenshot("death-" + name);
		context.runOnClient(client -> ReplayedFabricClient.get().controller().session().timeline().setPaused(false));

		context.runOnClient(client -> {
			Replay replay = ReplayedFabricClient.get().recorder().lastReplay();
			if (!ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError(name + ": replay is not playing");
			}
			if (!expectedCauses.contains(replay.death().cause())) {
				throw new AssertionError(name + ": expected cause " + expectedCauses + " but got "
						+ replay.death().cause() + " (damage type " + replay.death().damageTypeId() + ")");
			}
			if (replay.frameCount() < 40) {
				throw new AssertionError(name + ": replay too short: " + replay.frameCount() + " frames");
			}
			if (replay.entity(replay.localPlayerId()) == null) {
				throw new AssertionError(name + ": local player missing from replay");
			}
			if (expectKiller && (!replay.death().hasKiller() || replay.entity(replay.death().killerEntityId()) == null)) {
				throw new AssertionError(name + ": killer missing from replay: " + replay.death());
			}
			System.out.println("[Replayed test] " + name + " OK: \"" + replay.death().message() + "\" cause="
					+ replay.death().cause() + " damage=" + replay.death().damageTypeId() + " killer="
					+ replay.death().killerName() + " frames=" + replay.frameCount()
					+ " entities=" + replay.entities().size());
		});

		// Leaving the replay must always lead back to the respawn screen.
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(DeathScreen.class);
		context.waitTicks(25);
		context.clickScreenButton("deathScreen.respawn");
		context.waitFor(client -> client.player != null && client.player.isAlive() && client.screen == null, 200);
		context.runOnClient(client -> {
			if (ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError(name + ": replay still playing after respawn");
			}
		});
	}
}
