package com.fernsehheft.replayed.platform.fabric;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.data.WorldSnapshot;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.command.ReplayedCommands;
import com.fernsehheft.replayed.platform.fabric.config.ConfigStore;
import com.fernsehheft.replayed.platform.fabric.death.DeathTracker;
import com.fernsehheft.replayed.platform.fabric.input.ReplayedKeys;
import com.fernsehheft.replayed.platform.fabric.playback.ReplayController;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import com.fernsehheft.replayed.platform.fabric.record.FrameCapture;
import com.fernsehheft.replayed.platform.fabric.record.WorldCapture;
import com.fernsehheft.replayed.platform.fabric.screen.PendingReplayScreen;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayBrowserScreen;
import com.fernsehheft.replayed.platform.fabric.screen.TitleScreenButton;
import com.fernsehheft.replayed.platform.fabric.storage.ReplayStorage;
import com.fernsehheft.replayed.platform.fabric.theater.ReplayTheater;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.TitleScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric entry point. Wires the loader-independent core (recording, replays, playback timeline) to
 * Fabric events and Minecraft's client.
 *
 * <p>Per client tick, in this order:
 * <ol>
 *     <li>the death tracker checks for respawns and fallback deaths,</li>
 *     <li>the current world state is recorded into the ring buffer,</li>
 *     <li>the replay that is playing (if any) advances its ghosts and camera.</li>
 * </ol>
 */
public final class ReplayedFabricClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger(ReplayedCore.MOD_NAME);

	private static final Set<String> REPORTED_AREAS = ConcurrentHashMap.newKeySet();

	/** Respawning further away than this from the place of death counts as "moved away". */
	private static final double MOVED_AWAY_DISTANCE = 128.0;

	private static ReplayedFabricClient instance;

	private final ConfigStore configStore = new ConfigStore();
	private ReplayedConfig config;
	private ReplayRecorder recorder;
	private FrameCapture capture;
	private DeathTracker deathTracker;
	private ReplayController controller;
	private ReplayStorage storage;
	private ReplayTheater theater;
	private boolean autoplaySkipped;
	/** Blocks around the latest death, captured when it happened, until its replay is finished. */
	private WorldSnapshot pendingWorld;

	public static ReplayedFabricClient get() {
		return instance;
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		config = configStore.load();
		recorder = new ReplayRecorder(config.bufferSeconds, config.postDeathTicks, this::onReplayReady);
		capture = new FrameCapture(recorder);
		recorder.setFinisher(this::addWorldSnapshot);
		deathTracker = new DeathTracker(recorder, this::onDeathDetected);
		controller = new ReplayController();
		storage = new ReplayStorage();
		theater = new ReplayTheater();

		ReplayedKeys.init();
		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			resetRecording();
			theater.onJoin(client);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			controller.stop();
			resetRecording();
			theater.onDisconnect();
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof TitleScreen) {
				TitleScreenButton.add(client, screen, width, height);
			}
		});
		ClientCommandRegistrationCallback.EVENT.register(ReplayedCommands::register);
		LOGGER.info("Replayed initialized, recording the last {} seconds", config.bufferSeconds);
	}

	private void onEndTick(Minecraft client) {
		if (client.level != null && client.player != null && !client.isPaused()) {
			try {
				deathTracker.tick(client);
				capture.capture(client, config.entityRadius, config.recordItems, deathTracker::isOfInterest);
			} catch (RuntimeException e) {
				// Never let a recording problem crash the game: start over with an empty buffer.
				reportError("recording", e);
				recorder.reset();
			}
		}
		controller.tick(client);
		theater.tick(client);
		theater.processExit(client);
		while (ReplayedKeys.OPEN_BROWSER.consumeClick()) {
			if (client.screen == null) {
				client.setScreen(new ReplayBrowserScreen(null));
			}
		}
	}

	/**
	 * Logs an unexpected error. The full stack trace is logged the first time per area, later
	 * occurrences only as a single line, so a recurring problem can not flood the log.
	 */
	public static void reportError(String area, Throwable error) {
		if (REPORTED_AREAS.add(area)) {
			LOGGER.error("Unexpected error in {}; Replayed keeps running without it", area, error);
		} else {
			LOGGER.warn("Unexpected error in {} again: {}", area, error.toString());
		}
	}

	private void resetRecording() {
		recorder.reset();
		deathTracker.reset();
	}

	/** Called by the recorder once the moments around a death are fully recorded. */
	private void onReplayReady(Replay replay) {
		LOGGER.info("Recorded death replay: \"{}\" ({}, {} frames, {} entities)", replay.death().message(),
				replay.death().cause().shortName(), replay.frameCount(), replay.entities().size());
		if (config.autoSave) {
			storage.saveAsync(replay, false);
		}
		Minecraft client = Minecraft.getInstance();
		// Only play automatically while the player is dead: with immediate respawn enabled, the
		// player is already back in the game and the replay stays available via /replayed play.
		if (config.replayMode != ReplayMode.AUTO || autoplaySkipped) {
			return;
		}
		if (client.screen instanceof PendingReplayScreen pending) {
			controller.play(replay, pending.deathScreen(), false, false);
		} else if (client.screen instanceof DeathScreen deathScreen) {
			controller.play(replay, deathScreen, false, false);
		} else if (wasMovedAway(client, replay)) {
			// The server respawned the player somewhere else before the replay could start (auto
			// respawn on many servers). Keep the replay for the main menu instead of losing it.
			controller.sceneUnavailable(replay);
		}
	}

	/** Whether the player is now in another world, another dimension or far from the place of death. */
	private static boolean wasMovedAway(Minecraft client, Replay replay) {
		if (client.level == null || client.player == null) {
			return true;
		}
		if (!client.level.dimension().identifier().toString().equals(replay.death().dimension())) {
			return true;
		}
		double distanceSq = client.player.distanceToSqr(replay.death().x(), replay.death().y(), replay.death().z());
		return distanceSq > MOVED_AWAY_DISTANCE * MOVED_AWAY_DISTANCE || !ReplaySession.isSceneLoaded(client.level, replay);
	}

	/**
	 * Right after a death: in automatic mode, the vanilla death screen (just opened by the game) is
	 * replaced by an empty screen until the replay is ready, so the replay comes first and the death
	 * screen only after it.
	 */
	private void onDeathDetected(DeathInfo death, int localPlayerId) {
		autoplaySkipped = false;
		Minecraft client = Minecraft.getInstance();
		// Capture the surroundings now: right after a death some servers move the player away.
		pendingWorld = null;
		if (client.level != null) {
			try {
				List<TickFrame> frames = new ArrayList<>(recorder.buffer().size());
				for (int i = 0; i < recorder.buffer().size(); i++) {
					frames.add(recorder.buffer().get(i));
				}
				pendingWorld = WorldCapture.capture(client.level, frames, death, localPlayerId);
			} catch (RuntimeException e) {
				reportError("world snapshot", e);
			}
		}
		if (config.replayMode == ReplayMode.AUTO && client.screen instanceof DeathScreen deathScreen) {
			client.setScreen(new PendingReplayScreen(deathScreen, config.postDeathTicks));
		}
	}

	/** The player skipped the replay of the current death before it started. */
	public void skipAutoplay() {
		autoplaySkipped = true;
	}

	/** Adds the blocks captured at the moment of death; without them the replay simply has no surroundings. */
	private Replay addWorldSnapshot(Replay replay) {
		WorldSnapshot world = pendingWorld;
		pendingWorld = null;
		return world == null ? replay : replay.withWorld(world);
	}

	/**
	 * The replay of the death the player has not respawned from yet, or {@code null} if it is not
	 * ready (still recording the moment after death) or the player is alive.
	 */
	public Replay replayForCurrentDeath() {
		return recorder.state() == ReplayRecorder.State.WAITING_FOR_RESPAWN ? recorder.lastReplay() : null;
	}

	/** Replaces the active settings, saves them and applies them to the recorder. */
	public void applyConfig(ReplayedConfig newConfig) {
		boolean recordingChanged = newConfig.bufferSeconds != config.bufferSeconds
				|| newConfig.postDeathTicks != config.postDeathTicks;
		config = newConfig;
		configStore.save(config);
		if (recordingChanged) {
			recorder.configure(config.bufferSeconds, config.postDeathTicks);
		}
	}

	public ReplayedConfig config() {
		return config;
	}

	public ReplayRecorder recorder() {
		return recorder;
	}

	public DeathTracker deathTracker() {
		return deathTracker;
	}

	public ReplayController controller() {
		return controller;
	}

	public ReplayStorage storage() {
		return storage;
	}

	public ReplayTheater theater() {
		return theater;
	}
}
