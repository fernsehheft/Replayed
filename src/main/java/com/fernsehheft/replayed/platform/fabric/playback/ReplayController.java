package com.fernsehheft.replayed.platform.fabric.playback;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Owns the replay session that is currently playing, if any, and its screen.
 *
 * <p>Starting a replay is deferred to the next end of a client tick. This keeps the session out
 * of packet handlers and command execution, where opening a screen could be overridden right away.
 */
public final class ReplayController {
	private ReplaySession session;
	private Replay pendingReplay;
	private Screen pendingReturnScreen;
	private CameraMode pendingCamera;

	/**
	 * Requests playback of a replay.
	 *
	 * @param returnScreen screen to show once the replay is closed (for example the death screen),
	 *                     may be {@code null}
	 */
	public void play(Replay replay, Screen returnScreen, CameraMode cameraMode) {
		pendingReplay = replay;
		pendingReturnScreen = returnScreen;
		pendingCamera = cameraMode;
	}

	/** Called at the end of every client tick. */
	public void tick(Minecraft client) {
		if (pendingReplay != null) {
			Replay replay = pendingReplay;
			Screen returnScreen = pendingReturnScreen;
			pendingReplay = null;
			pendingReturnScreen = null;
			startNow(client, replay, returnScreen, pendingCamera);
		}
		if (session != null) {
			session.tick();
			if (!session.isRunning()) {
				// The world was left or the player entity disappeared; close the replay screen too.
				session = null;
				if (client.screen instanceof ReplayScreen) {
					client.setScreen(null);
				}
			}
		}
	}

	private void startNow(Minecraft client, Replay replay, Screen returnScreen, CameraMode cameraMode) {
		stop();
		ReplaySession started = ReplaySession.start(client, replay, cameraMode);
		if (started == null) {
			if (client.player != null) {
				client.player.displayClientMessage(Component.translatable("replayed.message.wrong_dimension"), false);
			}
			return;
		}
		session = started;
		client.setScreen(new ReplayScreen(this, started, returnScreen));
	}

	/** Stops the current replay, if any. Ghosts are removed and the camera returns to the player. */
	public void stop() {
		if (session != null) {
			session.stop();
			session = null;
		}
	}

	/** Stops the given session if it is the current one; used by screens that own a session. */
	public void stop(ReplaySession owned) {
		if (session == owned) {
			stop();
		} else {
			owned.stop();
		}
	}

	public boolean isPlaying() {
		return session != null && session.isRunning();
	}

	public ReplaySession session() {
		return session;
	}
}
