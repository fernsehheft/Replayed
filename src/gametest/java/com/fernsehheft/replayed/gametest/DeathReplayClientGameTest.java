package com.fernsehheft.replayed.gametest;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.config.TransitionStyle;
import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.input.ReplayedKeys;
import com.fernsehheft.replayed.platform.fabric.playback.GhostRegistry;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import com.fernsehheft.replayed.platform.fabric.record.FrameCapture;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayBrowserScreen;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayScreen;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayedConfigScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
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
	/** Set whenever a vanilla death screen is drawn; used to check that the replay comes first. */
	private static volatile boolean deathScreenRendered;
	/** Simulates another mod that breaks when a client-only player copy is added to the world. */
	private static volatile boolean breakPlayerGhosts;

	@Override
	public void runTest(ClientGameTestContext context) {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (breakPlayerGhosts && entity instanceof net.minecraft.client.player.RemotePlayer && entity.getId() < 0) {
				throw new IllegalStateException("simulated incompatible mod");
			}
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof DeathScreen) {
				ScreenEvents.afterRender(screen).register((s, graphics, mouseX, mouseY, delta) -> deathScreenRendered = true);
			}
		});
		normalWorld(context);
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

			camerasAndControls(context, server);
			playsToTheEndAndReturns(context, server);
			buttonModeShowsRewatchButton(context, server);
			autoSaveAndBrowser(context, server);
			crowdedScene(context, server);
			serverMovesPlayerAway(context, server);
		}
		watchFromMainMenu(context);
	}

	/**
	 * A normal (not flat) world, like players actually use. Flat test worlds hide camera bugs: an
	 * unplaced camera at 0 0 0 sees open sky there, but solid stone in a normal world.
	 */
	private void normalWorld(ClientGameTestContext context) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().setUseConsistentSettings(false).create()) {
			singleplayer.getClientWorld().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("difficulty normal");
			server.runCommand("time set day");
			context.waitTicks(100);
			deathScreenRendered = false;
			Replay before = context.computeOnClient(client -> ReplayedFabricClient.get().recorder().lastReplay());
			server.runCommand("execute at @p run summon zombie ~3 ~ ~ {NoAI:1b}");
			context.waitTicks(40);
			server.runCommand("execute as @p run damage @s 1000 minecraft:mob_attack by @e[type=zombie,limit=1,sort=nearest]");
			context.waitFor(client -> ReplayedFabricClient.get().recorder().lastReplay() != before, 200);
			context.waitFor(client -> client.screen instanceof ReplayScreen, 60);
			context.waitTicks(50);
			context.takeScreenshot("normal-world-replay");
			context.runOnClient(client -> {
				ReplaySession session = session();
				if (session == null) {
					throw new AssertionError("no replay session in a normal world");
				}
				Replay replay = session.replay();
				var camera = client.getCameraEntity();
				double distance = Math.sqrt(camera.distanceToSqr(replay.death().x(), replay.death().y(), replay.death().z()));
				System.out.println("[Replayed test] normal world: camera at " + camera.position() + ", death at "
						+ replay.death().x() + " " + replay.death().y() + " " + replay.death().z() + ", distance " + distance
						+ ", local player id " + replay.localPlayerId() + ", entities " + replay.entities().keySet()
						+ ", frame0 ids " + java.util.Arrays.toString(java.util.Arrays.copyOf(replay.frame(0).entityId, replay.frame(0).count)));
				if (distance > 12.0) {
					throw new AssertionError("replay camera is " + distance + " blocks away from the death");
				}
			});
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(2);
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(DeathScreen.class);
			respawn(context, "normal world");
			System.out.println("[Replayed test] normal world OK");

			// Another mod prevents the player copy: the world and the killer must stay visible.
			breakPlayerGhosts = true;
			Replay previous = context.computeOnClient(client -> ReplayedFabricClient.get().recorder().lastReplay());
			context.waitTicks(60);
			server.runCommand("execute at @p run summon zombie ~3 ~ ~ {NoAI:1b}");
			context.waitTicks(40);
			server.runCommand("execute as @p run damage @s 1000 minecraft:mob_attack by @e[type=zombie,limit=1,sort=nearest]");
			context.waitFor(client -> ReplayedFabricClient.get().recorder().lastReplay() != previous, 200);
			context.waitFor(client -> client.screen instanceof ReplayScreen, 60);
			context.waitTicks(50);
			context.takeScreenshot("normal-world-player-copy-blocked");
			context.runOnClient(client -> {
				ReplaySession session = session();
				if (session == null || !session.isRunning()) {
					throw new AssertionError("replay stopped although only the player copy failed");
				}
				Replay replay = session.replay();
				double distance = Math.sqrt(client.getCameraEntity().distanceToSqr(replay.death().x(), replay.death().y(), replay.death().z()));
				if (distance > 12.0 || session.effectiveCameraMode() != CameraMode.ORBIT) {
					throw new AssertionError("fallback camera wrong: " + session.effectiveCameraMode() + " at distance " + distance);
				}
			});
			breakPlayerGhosts = false;
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(2);
			context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(DeathScreen.class);
			respawn(context, "player copy blocked");
			System.out.println("[Replayed test] player copy blocked OK: orbit camera fallback");
		}
	}

	/** From the title screen, a saved replay opens in a temporary world with its surroundings. */
	private void watchFromMainMenu(ClientGameTestContext context) {
		context.waitForScreen(TitleScreen.class);
		context.waitTicks(5);
		context.takeScreenshot("title-screen");
		context.clickScreenButton("replayed.browser.title");
		context.waitForScreen(ReplayBrowserScreen.class);
		context.runOnClient(client -> ((ReplayBrowserScreen) client.screen).select(0));
		context.waitTicks(2);
		context.takeScreenshot("browser-main-menu");
		context.clickScreenButton("replayed.browser.play");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 20 * 90);
		context.waitTicks(60);
		context.takeScreenshot("theater");
		context.runOnClient(client -> {
			if (!ReplayedFabricClient.get().controller().isPlaying() || client.getSingleplayerServer() == null) {
				throw new AssertionError("replay is not playing in the theater");
			}
			var replay = ReplayedFabricClient.get().controller().session().replay();
			if (replay.world() == null) {
				throw new AssertionError("saved replay has no world snapshot");
			}
			// The recorded ground must have been rebuilt below the death position.
			var below = net.minecraft.core.BlockPos.containing(replay.death().x(), replay.death().y() - 1, replay.death().z());
			if (client.level.getBlockState(below).isAir()) {
				throw new AssertionError("theater has no ground at the death position");
			}
		});
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitFor(client -> client.screen instanceof ReplayBrowserScreen && client.level == null, 20 * 30);
		java.nio.file.Path theaterWorld = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir()
				.resolve("replayed").resolve("theater").resolve("theater");
		if (java.nio.file.Files.exists(theaterWorld)) {
			throw new AssertionError("temporary theater world was not deleted");
		}
		context.setScreen(() -> new TitleScreen());
		System.out.println("[Replayed test] main menu theater OK");
	}

	/**
	 * Moves the player to a fresh spot, records a few seconds, runs the given commands, and checks
	 * that the resulting death produces a replay that starts automatically and can be skipped.
	 */
	private void dieAndCheck(ClientGameTestContext context, TestServerContext server, String name,
			Set<DeathCause> expectedCauses, boolean expectKiller, String... commands) {
		deathScreenRendered = false;
		Replay replay = die(context, server, commands);
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);

		context.waitTicks(12);
		context.takeScreenshot("intro-" + name);
		if (deathScreenRendered) {
			throw new AssertionError(name + ": the vanilla death screen was shown before the replay");
		}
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

		// Without a killer, the killer camera falls back to the chase camera.
		if (!expectKiller) {
			context.runOnClient(client -> {
				session().setCameraMode(CameraMode.KILLER);
				if (session().effectiveCameraMode() != CameraMode.CHASE) {
					throw new AssertionError(name + ": killer camera without killer should fall back to chase");
				}
				session().setCameraMode(CameraMode.CHASE);
			});
		}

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

	/** All camera modes work, and the playback keys and on-screen controls change the playback. */
	private void camerasAndControls(ClientGameTestContext context, TestServerContext server) {
		withConfig(context, config -> config.introAnimation = TransitionStyle.NONE);
		die(context, server,
				"execute at @p run summon zombie ~4 ~ ~3 {NoAI:1b}",
				"WAIT",
				"execute as @p run damage @s 1000 minecraft:mob_attack by @e[type=zombie,limit=1,sort=nearest]");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(5);

		for (CameraMode mode : CameraMode.values()) {
			context.runOnClient(client -> {
				ReplaySession session = session();
				session.setCameraMode(mode);
				session.seek(Math.max(0, session.replay().deathFrame() - 2));
				session.timeline().setPaused(true);
			});
			context.waitTicks(4);
			context.takeScreenshot("camera-" + mode.id());
			context.runOnClient(client -> {
				if (session().effectiveCameraMode() != mode) {
					throw new AssertionError("camera " + mode + " fell back to " + session().effectiveCameraMode());
				}
			});
		}
		System.out.println("[Replayed test] camera modes OK");

		// Keys: pause toggles, faster/slower step the speed, seeking moves, restart rewinds and resumes.
		context.runOnClient(client -> {
			session().setCameraMode(CameraMode.CHASE);
			session().timeline().setPaused(false);
			session().seek(40);
		});
		// The default keys, like in a video player: Space pauses, arrow keys change the speed.
		context.getInput().pressKey(GLFW.GLFW_KEY_SPACE);
		context.waitTicks(2);
		check(context, "pause", session -> session.timeline().isPaused());
		context.getInput().pressKey(GLFW.GLFW_KEY_RIGHT);
		check(context, "faster", session -> session.timeline().speed() == 2.0F);
		context.getInput().pressKey(GLFW.GLFW_KEY_LEFT);
		context.getInput().pressKey(GLFW.GLFW_KEY_LEFT);
		check(context, "slower", session -> session.timeline().speed() == 0.5F);
		double before = context.computeOnClient(client -> session().timeline().position());
		context.getInput().pressKey(ReplayedKeys.SEEK_BACK);
		check(context, "seek back", session -> session.timeline().position() <= before - 19);
		context.getInput().pressKey(ReplayedKeys.NEXT_CAMERA);
		check(context, "next camera", session -> session.cameraMode() == CameraMode.KILLER);
		context.getInput().pressKey(ReplayedKeys.RESTART);
		context.waitTicks(1);
		check(context, "restart", session -> !session.timeline().isPaused() && session.timeline().position() < 5);

		// Saving with the key writes a file in the background.
		int filesBefore = savedReplayCount(context);
		context.getInput().pressKey(ReplayedKeys.SAVE);
		context.waitFor(client -> savedReplayCount() > filesBefore, 100);
		System.out.println("[Replayed test] save key OK");

		// Moving the mouse reveals the controls.
		context.runOnClient(client -> session().timeline().setPaused(true));
		context.getInput().setCursorPos(400, 300);
		context.getInput().moveCursor(30, 5);
		context.waitTicks(8);
		context.takeScreenshot("controls");
		System.out.println("[Replayed test] playback controls OK");

		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(DeathScreen.class);
		respawn(context, "controls");
		withConfig(context, config -> config.introAnimation = TransitionStyle.REWIND);
	}

	/** Auto-save stores every death; the browser lists saved replays and plays them. */
	private void autoSaveAndBrowser(ClientGameTestContext context, TestServerContext server) {
		withConfig(context, config -> config.autoSave = true);
		int before = savedReplayCount(context);
		die(context, server, "execute at @p run summon skeleton ~3 ~ ~3 {NoAI:1b}", "WAIT",
				"execute as @p run damage @s 1000 minecraft:arrow by @e[type=skeleton,limit=1,sort=nearest]");
		context.waitFor(client -> savedReplayCount() > before, 100);
		System.out.println("[Replayed test] auto-save OK");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(DeathScreen.class);
		respawn(context, "auto-save");
		withConfig(context, config -> config.autoSave = false);

		// Stand where the newest replay was recorded, so its surroundings are loaded.
		server.runCommand("tp @p " + nextX + " -60 0 0 0");
		context.waitTicks(40);
		context.setScreen(() -> new ReplayBrowserScreen(null));
		context.waitTicks(5);
		context.runOnClient(client -> {
			ReplayBrowserScreen browser = (ReplayBrowserScreen) client.screen;
			if (browser.replayCount() < 2) {
				throw new AssertionError("browser lists " + browser.replayCount() + " replays");
			}
			browser.select(0);
		});
		context.waitTicks(2);
		context.takeScreenshot("browser");
		context.clickScreenButton("replayed.browser.play");
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(50);
		context.takeScreenshot("saved-replay");
		context.runOnClient(client -> {
			if (!ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError("saved replay is not playing");
			}
		});
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(ReplayBrowserScreen.class);
		context.setScreen(() -> null);
		System.out.println("[Replayed test] browser OK");
	}

	/** Hundreds of entities around the player: recording stays within its limit, the replay still plays. */
	private void crowdedScene(ClientGameTestContext context, TestServerContext server) {
		String[] commands = new String[402];
		for (int i = 0; i < 400; i++) {
			commands[i] = "execute at @p run summon chicken ~" + (i % 20 - 10) + " ~ ~" + (i / 20 - 10) + " {NoAI:1b}";
		}
		commands[400] = "WAIT";
		commands[401] = "kill @p";
		Replay replay = die(context, server, commands);
		context.waitFor(client -> client.screen instanceof ReplayScreen, 40);
		context.waitTicks(45);
		context.runOnClient(client -> {
			session().seek(Math.max(0, session().replay().deathFrame() - 2));
			session().timeline().setPaused(true);
		});
		context.waitTicks(4);
		context.takeScreenshot("crowded");
		int ghosts = context.computeOnClient(client -> {
			int count = 0;
			for (net.minecraft.world.entity.Entity entity : client.level.entitiesForRendering()) {
				if (GhostRegistry.isGhost(entity)) {
					count++;
				}
			}
			return count;
		});
		if (ghosts < 200) {
			throw new AssertionError("expected hundreds of ghosts in the crowded replay, found " + ghosts);
		}
		int max = 0;
		for (int i = 0; i < replay.frameCount(); i++) {
			max = Math.max(max, replay.frame(i).count);
		}
		// Player + capped entities (attackers would come on top, there are none here).
		if (max > FrameCapture.MAX_ENTITIES_PER_FRAME + 1) {
			throw new AssertionError("frame holds " + max + " entities, limit is " + FrameCapture.MAX_ENTITIES_PER_FRAME);
		}
		context.runOnClient(client -> {
			if (!ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError("crowded replay is not playing");
			}
		});
		System.out.println("[Replayed test] crowded scene OK: max " + max + " entities per frame, " + ghosts + " ghosts shown");
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(DeathScreen.class);
		respawn(context, "crowded");
		server.runCommand("kill @e[type=chicken]");
	}

	/**
	 * Like many public servers: the player is respawned far away right after dying, so the place of
	 * death unloads on the client. The replay must not play in emptiness; it is saved instead.
	 */
	private void serverMovesPlayerAway(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("spawnpoint @p 4000 -60 0");
		int savedBefore = savedReplayCount(context);
		nextX += 64;
		server.runCommand("tp @p " + nextX + " -60 0 0 0");
		context.waitTicks(60);
		Replay before = context.computeOnClient(client -> ReplayedFabricClient.get().recorder().lastReplay());
		server.runCommand("kill @p");
		context.waitTicks(3);
		server.runOnServer(minecraftServer -> {
			for (var player : java.util.List.copyOf(minecraftServer.getPlayerList().getPlayers())) {
				minecraftServer.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
			}
		});
		context.waitFor(client -> ReplayedFabricClient.get().recorder().lastReplay() != before, 200);
		context.waitFor(client -> savedReplayCount() > savedBefore, 200);
		context.waitTicks(40);
		context.takeScreenshot("moved-away");
		context.runOnClient(client -> {
			if (client.screen instanceof ReplayScreen || ReplayedFabricClient.get().controller().isPlaying()) {
				throw new AssertionError("replay plays although the place of death is not loaded");
			}
		});
		server.runCommand("spawnpoint @p 0 -60 0");
		System.out.println("[Replayed test] moved away by server OK: replay saved instead of shown empty");
	}

	private static int savedReplayCount(ClientGameTestContext context) {
		return context.computeOnClient(client -> savedReplayCount());
	}

	private static int savedReplayCount() {
		try {
			return ReplayedFabricClient.get().storage().library().list().size();
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	private static ReplaySession session() {
		return ReplayedFabricClient.get().controller().session();
	}

	private static void check(ClientGameTestContext context, String what, java.util.function.Predicate<ReplaySession> condition) {
		context.runOnClient(client -> {
			if (!condition.test(session())) {
				throw new AssertionError("control '" + what + "' had no effect: position=" + session().timeline().position()
						+ " speed=" + session().timeline().speed() + " paused=" + session().timeline().isPaused()
						+ " camera=" + session().cameraMode());
			}
		});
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
