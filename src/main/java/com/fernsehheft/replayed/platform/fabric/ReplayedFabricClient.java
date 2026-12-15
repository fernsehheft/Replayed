package com.fernsehheft.replayed.platform.fabric;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.command.ReplayedCommands;
import com.fernsehheft.replayed.platform.fabric.config.ConfigStore;
import com.fernsehheft.replayed.platform.fabric.death.DeathTracker;
import com.fernsehheft.replayed.platform.fabric.input.ReplayedKeys;
import com.fernsehheft.replayed.platform.fabric.playback.ReplayController;
import com.fernsehheft.replayed.platform.fabric.record.FrameCapture;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayBrowserScreen;
import com.fernsehheft.replayed.platform.fabric.storage.ReplayStorage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

	private static ReplayedFabricClient instance;

	private final ConfigStore configStore = new ConfigStore();
	private ReplayedConfig config;
	private ReplayRecorder recorder;
	private FrameCapture capture;
	private DeathTracker deathTracker;
	private ReplayController controller;
	private ReplayStorage storage;

	public static ReplayedFabricClient get() {
		return instance;
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		config = configStore.load();
		recorder = new ReplayRecorder(config.bufferSeconds, config.postDeathTicks, this::onReplayReady);
		capture = new FrameCapture(recorder);
		deathTracker = new DeathTracker(recorder);
		controller = new ReplayController();
		storage = new ReplayStorage();

		ReplayedKeys.init();
		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> resetRecording());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			controller.stop();
			resetRecording();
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
		// Only play automatically while the death screen is up: with immediate respawn enabled, the
		// player is already back in the game and the replay stays available via /replayed play.
		if (config.replayMode == ReplayMode.AUTO && client.screen instanceof DeathScreen deathScreen) {
			controller.play(replay, deathScreen);
		}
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
}
