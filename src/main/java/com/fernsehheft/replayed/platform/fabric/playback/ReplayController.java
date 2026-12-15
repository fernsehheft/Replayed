package com.fernsehheft.replayed.platform.fabric.playback;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Owns the replay session that is currently playing, if any.
 *
 * <p>{@link #play} opens a {@link ReplayScreen}, which runs the intro animation, starts the
 * session at the right moment through {@link #startSession}, and stops it again for the outro.
 * Opening the screen is deferred to the next end of a client tick, so it is never done from inside
 * a packet handler or a command, where another screen change could override it right away.
 */
public final class ReplayController {
	private ReplaySession session;
	private Replay pendingReplay;
	private Screen pendingReturnScreen;
	private boolean pendingAnyDimension;

	/**
	 * Requests playback of a replay.
	 *
	 * @param returnScreen screen to show once the replay is over (usually the death screen), may be
	 *                     {@code null}
	 */
	public void play(Replay replay, Screen returnScreen) {
		play(replay, returnScreen, false);
	}

	/**
	 * @param anyDimension allow playing in another dimension than the recording (saved replays)
	 */
	public void play(Replay replay, Screen returnScreen, boolean anyDimension) {
		pendingReplay = replay;
		pendingReturnScreen = returnScreen;
		pendingAnyDimension = anyDimension;
	}

	/** Called at the end of every client tick. */
	public void tick(Minecraft client) {
		if (pendingReplay != null) {
			Replay replay = pendingReplay;
			Screen returnScreen = pendingReturnScreen;
			pendingReplay = null;
			pendingReturnScreen = null;
			stop();
			client.setScreen(new ReplayScreen(this, replay, returnScreen, pendingAnyDimension));
		}
		if (session != null) {
			try {
				session.tick();
			} catch (RuntimeException e) {
				// Stop the replay instead of crashing; the replay screen then returns to the respawn screen.
				ReplayedFabricClient.reportError("replay playback", e);
				session.stop();
			}
			if (!session.isRunning()) {
				// The world was left or the player entity disappeared; the screen notices this too.
				session = null;
			}
		}
	}

	/**
	 * Starts showing the replay in the world: ghosts appear and the camera switches.
	 *
	 * @return the session, or {@code null} if the replay can not be shown here
	 */
	public ReplaySession startSession(Minecraft client, Replay replay, CameraMode cameraMode, boolean anyDimension) {
		stop();
		session = ReplaySession.start(client, replay, cameraMode, anyDimension);
		if (session == null && client.player != null) {
			client.player.displayClientMessage(Component.translatable("replayed.message.wrong_dimension"), false);
		}
		return session;
	}

	/** Stops the current replay, if any. Ghosts are removed and the camera returns to the player. */
	public void stop() {
		if (session != null) {
			session.stop();
			session = null;
		}
	}

	/** Stops the given session; used by the screen that owns it. */
	public void stop(ReplaySession owned) {
		if (owned == null) {
			return;
		}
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
