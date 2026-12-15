package com.fernsehheft.replayed.gametest;

import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.config.TransitionStyle;
import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayScreen;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayedConfigScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.DeathScreen;
import org.lwjgl.glfw.GLFW;

import java.util.Set;
import java.util.function.Consumer;

/**
 * Dies in many different ways inside a real client and checks that a replay is recorded and starts
 * automatically every time, that it can be skipped, that it ends on its own, and that the player
 * always gets back to the respawn screen.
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

			context.setScreen(() -> new ReplayedConfigScreen(null));
			context.waitTicks(5);
			context.takeScreenshot("config-screen");
			context.setScreen(() -> null);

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
			dieAndCheck(context, server, "explosion", Set.of(DeathCause.EXPLOSION), false,
					"execute at @p run summon tnt ~1 ~ ~ {fuse:30}",
					"execute at @p run summon tnt ~-1 ~ ~ {fuse:30}",
					"execute at @p run summon tnt ~ ~ ~1 {fuse:30}",
					"execute at @p run summon tnt ~ ~ ~-1 {fuse:30}");

			playsToTheEndAndReturns(context, server);
			buttonModeShowsRewatchButton(context, server);
		}
	}

	/**
	 * Moves the player to a fresh spot, records a few seconds, runs the given commands, and checks
	 * that the resulting death produces a replay that starts automatically and can be skipped.
	 */
	private void dieAndCheck(ClientGameTestContext context, TestServerContext server, String name,
			Set<DeathCause> expectedCauses, boolean expectKiller, String... commands) {
		Replay replay = die(context, server, commands);
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);

		context.waitTicks(12);
		context.takeScreenshot("intro-" + name);
		context.waitTicks(40);
		context.takeScreenshot("replay-" + name);

		context.runOnClient(client -> {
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

		// Look at the moment of death as well: that is where killers and projectiles are visible.
		context.runOnClient(client -> {
			ReplaySession session = ReplayedFabricClient.get().controller().session();
			session.seek(Math.max(0, session.replay().deathFrame() - 3));
			session.timeline().setPaused(true);
		});
		context.waitTicks(5);
		context.takeScreenshot("death-" + name);
		context.runOnClient(client -> ReplayedFabricClient.get().controller().session().timeline().setPaused(false));

		// Escape skips to the outro, which ends on the respawn screen.
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(8);
		context.takeScreenshot("outro-" + name);
		context.waitForScreen(DeathScreen.class);
		respawn(context, name);
	}

	/** Without interaction, the replay plays to its end and the outro leads to the respawn screen. */
	private void playsToTheEndAndReturns(ClientGameTestContext context, TestServerContext server) {
		withConfig(context, config -> {
			config.introAnimation = TransitionStyle.BLINK;
			config.outroAnimation = TransitionStyle.FLASH;
		});
		die(context, server, "kill @p");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(5);
		context.takeScreenshot("intro-blink");
		context.waitFor(client -> client.screen instanceof DeathScreen, 20 * 40);
		context.runOnClient(client -> {
			if (ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError("replay still playing on the death screen");
			}
		});
		System.out.println("[Replayed test] natural end OK");
		respawn(context, "natural end");
		withConfig(context, config -> {
			config.introAnimation = TransitionStyle.REWIND;
			config.outroAnimation = TransitionStyle.FADE;
		});
	}

	/** In button mode nothing plays automatically; the death screen offers "Rewatch Death". */
	private void buttonModeShowsRewatchButton(ClientGameTestContext context, TestServerContext server) {
		withConfig(context, config -> config.replayMode = ReplayMode.BUTTON);
		die(context, server, "kill @p");
		context.waitTicks(30);
		context.runOnClient(client -> {
			if (!(client.screen instanceof DeathScreen)) {
				throw new AssertionError("button mode must stay on the death screen, but got " + client.screen);
			}
		});
		context.takeScreenshot("death-screen-button");
		context.clickScreenButton("replayed.button.rewatch");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(40);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(DeathScreen.class);
		System.out.println("[Replayed test] button mode OK");
		respawn(context, "button mode");
		withConfig(context, config -> config.replayMode = ReplayMode.AUTO);
	}

	/** Teleports to a fresh spot, records a few seconds, runs the commands and waits for the replay. */
	private Replay die(ClientGameTestContext context, TestServerContext server, String... commands) {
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
		return context.computeOnClient(client -> ReplayedFabricClient.get().recorder().lastReplay());
	}

	private static void respawn(ClientGameTestContext context, String name) {
		context.waitFor(client -> client.screen instanceof DeathScreen screen
				&& screen.children().stream().anyMatch(child -> child instanceof net.minecraft.client.gui.components.Button button && button.active), 60);
		context.clickScreenButton("deathScreen.respawn");
		context.waitFor(client -> client.player != null && client.player.isAlive() && client.screen == null, 200);
		context.runOnClient(client -> {
			if (ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError(name + ": replay still playing after respawn");
			}
		});
	}

	private static void withConfig(ClientGameTestContext context, Consumer<ReplayedConfig> change) {
		context.runOnClient(client -> {
			ReplayedConfig config = ReplayedFabricClient.get().config().copy();
			change.accept(config);
			ReplayedFabricClient.get().applyConfig(config.sanitize());
		});
	}
}
