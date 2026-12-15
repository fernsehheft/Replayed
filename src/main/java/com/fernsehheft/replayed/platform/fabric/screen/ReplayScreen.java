package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.config.TransitionStyle;
import com.fernsehheft.replayed.core.playback.PlaybackTimeline;
import com.fernsehheft.replayed.core.playback.ReplaySequence;
import com.fernsehheft.replayed.core.playback.ReplaySequence.Phase;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.input.ReplayedKeys;
import com.fernsehheft.replayed.platform.fabric.mixin.DeathScreenAccessor;
import com.fernsehheft.replayed.platform.fabric.playback.ReplayController;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Runs the whole sequence after a death: intro animation, the replay itself, outro animation, and
 * finally the screen it was opened from (usually the vanilla death screen).
 *
 * <p>The overlay is deliberately minimal: optional letterbox bars, the death message and a small
 * time display in the bottom right corner. Playback controls (restart, pause, speed, camera and a
 * timeline) fade in when the mouse moves and hide again on their own; every control also has a key.
 * Escape skips to the outro, a second press leaves at once.
 * Whatever happens, the screen ends by returning to the respawn screen, so respawning is never
 * blocked.
 */
public class ReplayScreen extends Screen {
	private static final int TEXT = 0xFFFFFFFF;
	private static final int MUTED = 0xFFB0B0B0;
	private static final int DEATH_RED = 0xFFFF6A6A;
	/** The skip hint fades out after this many ticks. */
	private static final int HINT_TICKS = 60;

	private final ReplayController controller;
	private final Replay replay;
	private final Screen returnScreen;
	private final ReplayedConfig config;
	private final ReplaySequence sequence;
	private final boolean anyDimension;
	private final boolean introOverReturnScreen;

	private ReplaySession session;
	private ReplayControls controls;
	private double lastMouseX = Double.NaN;
	private double lastMouseY = Double.NaN;
	private boolean finished;
	/** Set when the replay can not be shown here; the screen closes on its next tick. */
	private boolean failed;
	private boolean underlayInitialized;
	private int age;

	public ReplayScreen(ReplayController controller, Replay replay, Screen returnScreen, boolean anyDimension,
			boolean introOverReturnScreen) {
		super(Component.translatable("replayed.screen.title"));
		this.anyDimension = anyDimension;
		this.introOverReturnScreen = introOverReturnScreen;
		this.controller = controller;
		this.replay = replay;
		this.returnScreen = returnScreen;
		this.config = ReplayedFabricClient.get().config();
		this.sequence = new ReplaySequence(config.introAnimation, config.introTicks, config.outroAnimation, config.outroTicks);
	}

	@Override
	protected void init() {
		underlayInitialized = false;
		layoutControls();
		// The sequence may start directly with the replay visible (no intro or rewind intro).
		// Passing the current phase means "no phase change", so a resize never restarts anything.
		syncSessionWithPhase(sequence.phase());
	}

	@Override
	public void tick() {
		if (finished) {
			return;
		}
		age++;
		if (session != null && session.isRunning() && !session.isSceneLoaded()) {
			// The server moved the player away mid-replay: keep the replay instead of showing emptiness.
			controller.sceneUnavailable(replay);
			finish();
			return;
		}
		if (failed || session != null && !session.isRunning()) {
			// The world changed under us (disconnect, dimension change); bail out cleanly.
			finish();
			return;
		}
		if (controls != null) {
			controls.tick(sequence.acceptsControls() && controls.isOver(lastMouseX, lastMouseY));
		}
		Phase before = sequence.phase();
		// A paused replay never ends by itself: the viewer is looking at something.
		boolean playbackFinished = session != null && session.timeline().isFinished() && !session.timeline().isPaused();
		sequence.tick(playbackFinished);
		try {
			syncSessionWithPhase(before);
		} catch (RuntimeException e) {
			ReplayedFabricClient.reportError("replay sequence", e);
			finish();
			return;
		}
		if (!finished && sequence.phase() == Phase.DONE) {
			finish();
		}
	}

	/** Starts, drives and stops the session according to the current phase. */
	private void syncSessionWithPhase(Phase before) {
		Phase phase = sequence.phase();
		if (sequence.showsReplay() && session == null && !finished) {
			session = controller.startSession(minecraft, replay, config.defaultCamera, anyDimension);
			if (session == null) {
				failed = true;
				return;
			}
			controls = new ReplayControls(font, session);
			layoutControls();
			if (sequence.intro() == TransitionStyle.REWIND) {
				session.timeline().setPaused(true);
				session.seek(session.timeline().lastFrame());
			}
		}
		if (session == null) {
			return;
		}
		if (phase == Phase.INTRO_REVEAL && sequence.intro() == TransitionStyle.REWIND) {
			// Run time backwards from the death to the start, accelerating and then easing out.
			float t = ReplaySequence.smoothstep(sequence.progress(1.0F));
			session.scrubTo(session.timeline().lastFrame() * (1.0 - t));
		}
		if (before.ordinal() < Phase.PLAYING.ordinal() && phase.ordinal() >= Phase.PLAYING.ordinal()
				&& sequence.intro() == TransitionStyle.REWIND) {
			session.seek(0);
			session.timeline().setPaused(false);
		}
		if (!sequence.showsReplay() && phase.ordinal() > Phase.OUTRO_COVER.ordinal()) {
			controller.stop(session);
			session = null;
			controls = null;
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Phase phase = sequence.phase();

		try {
			if (!sequence.showsReplay()) {
				renderUnderlay(graphics, mouseX, mouseY, delta);
			} else {
				renderOverlay(graphics, phase, partial);
			}
		} catch (RuntimeException e) {
			// Drawing the overlay must never crash the game; leave the replay on the next tick.
			ReplayedFabricClient.reportError("replay overlay", e);
			failed = true;
		}

		graphics.nextStratum();
		TransitionRenderer.drawCover(graphics, sequence.activeStyle(), sequence.cover(partial), width, height);
	}

	/** Shows the screen we came from (or will return to) behind the transition. */
	private void renderUnderlay(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		// Right after a death the intro plays over the live view; the death screen only comes at the end.
		boolean intro = sequence.phase().ordinal() < Phase.PLAYING.ordinal();
		if (returnScreen == null || intro && !introOverReturnScreen) {
			return;
		}
		if (!underlayInitialized) {
			returnScreen.init(width, height);
			underlayInitialized = true;
		}
		returnScreen.renderWithTooltipAndSubtitles(graphics, -1, -1, delta);
	}

	private int bottomBarHeight() {
		return config.cinematicBars ? Math.max(16, height / 10) : 0;
	}

	private void layoutControls() {
		if (controls != null) {
			controls.layout(width, height, bottomBarHeight());
		}
	}

	private void renderOverlay(GuiGraphics graphics, Phase phase, float partial) {
		int barHeight = bottomBarHeight();
		if (config.cinematicBars) {
			float bars = switch (phase) {
				case INTRO_REVEAL -> sequence.intro() == TransitionStyle.REWIND ? 1.0F : ReplaySequence.smoothstep(sequence.progress(partial));
				case OUTRO_COVER -> 1.0F;
				default -> 1.0F;
			};
			TransitionRenderer.drawBars(graphics, bars, barHeight, width, height);
		}

		if (phase == Phase.INTRO_REVEAL && sequence.intro() == TransitionStyle.REWIND) {
			float progress = sequence.progress(partial);
			float strength = progress < 0.8F ? 1.0F : 1.0F - (progress - 0.8F) / 0.2F;
			TransitionRenderer.drawRewind(graphics, font, strength, age + partial, width, height);
		}

		int topTextY = config.cinematicBars ? (barHeight - font.lineHeight) / 2 + 1 : 10;
		if (config.showDeathMessage) {
			graphics.drawCenteredString(font, Component.literal(replay.death().message()), width / 2, topTextY, DEATH_RED);
		}

		int bottomTextY = config.cinematicBars ? height - barHeight + (barHeight - font.lineHeight) / 2 + 1 : height - font.lineHeight - 6;
		if (config.showTime && session != null) {
			PlaybackTimeline timeline = session.timeline();
			String time = formatSeconds(timeline.position() / ReplayedCore.TICKS_PER_SECOND)
					+ " / " + formatSeconds((double) timeline.lastFrame() / ReplayedCore.TICKS_PER_SECOND);
			graphics.drawString(font, time, width - font.width(time) - 8, bottomTextY, MUTED, false);
		}
		boolean controlsShown = controls != null && sequence.acceptsControls() && controls.isVisible();
		if (controlsShown) {
			controls.render(graphics, (int) lastMouseX, (int) lastMouseY, partial);
		} else if (age < HINT_TICKS + 20) {
			float alpha = age < HINT_TICKS ? 1.0F : 1.0F - (age - HINT_TICKS + partial) / 20.0F;
			if (alpha > 0.05F) {
				graphics.drawString(font, Component.translatable("replayed.screen.skip_hint"), 8, bottomTextY,
						TransitionRenderer.argb(alpha, MUTED), false);
			}
		}
	}

	/** Keep the world fully visible: no blur and no dark gradient behind the overlay. */
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			skip();
			return true;
		}
		if (session != null && controls != null && sequence.acceptsControls() && handlePlaybackKey(event)) {
			controls.wakeUp();
			afterPlaybackChange();
			return true;
		}
		return super.keyPressed(event);
	}

	private boolean handlePlaybackKey(KeyEvent event) {
		PlaybackTimeline timeline = session.timeline();
		if (ReplayedKeys.PAUSE.matches(event)) {
			controls.togglePause();
		} else if (ReplayedKeys.RESTART.matches(event)) {
			session.restart();
		} else if (ReplayedKeys.SEEK_BACK.matches(event)) {
			session.seek(timeline.position() - ReplayedCore.TICKS_PER_SECOND);
		} else if (ReplayedKeys.SEEK_FORWARD.matches(event)) {
			session.seek(timeline.position() + ReplayedCore.TICKS_PER_SECOND);
		} else if (ReplayedKeys.SLOWER.matches(event)) {
			timeline.stepSpeed(-1);
		} else if (ReplayedKeys.FASTER.matches(event)) {
			timeline.stepSpeed(1);
		} else if (ReplayedKeys.NEXT_CAMERA.matches(event)) {
			session.setCameraMode(session.cameraMode().next());
		} else if (ReplayedKeys.SAVE.matches(event)) {
			ReplayedFabricClient.get().storage().saveAsync(replay, true);
		} else {
			return false;
		}
		return true;
	}

	/** After the viewer moved away from the end, the replay must not run into the outro. */
	private void afterPlaybackChange() {
		if (session != null && !session.timeline().isFinished()) {
			sequence.resumePlaying();
		}
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (mouseX != lastMouseX || mouseY != lastMouseY) {
			lastMouseX = mouseX;
			lastMouseY = mouseY;
			if (controls != null) {
				controls.wakeUp();
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		lastMouseX = event.x();
		lastMouseY = event.y();
		if (controls != null && sequence.acceptsControls() && controls.mouseClicked(event.x(), event.y())) {
			afterPlaybackChange();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (controls != null && controls.mouseDragged(event.x())) {
			afterPlaybackChange();
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (controls != null && controls.mouseReleased()) {
			return true;
		}
		return super.mouseReleased(event);
	}

	/** First press continues with the outro, a second press (or one outside the replay) leaves at once. */
	private void skip() {
		if (sequence.showsReplay() && sequence.phase().ordinal() < Phase.OUTRO_COVER.ordinal()) {
			sequence.skipToOutro();
			syncSessionWithPhase(Phase.PLAYING);
		} else {
			finish();
		}
	}

	@Override
	public void onClose() {
		finish();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Called whenever this screen is replaced, including by other mods or disconnects. */
	@Override
	public void removed() {
		controller.stop(session);
		session = null;
	}

	private void finish() {
		if (finished) {
			return;
		}
		finished = true;
		sequence.finish();
		controller.stop(session);
		session = null;
		minecraft.setScreen(returnScreen);
		if (returnScreen instanceof DeathScreen deathScreen) {
			// The player has already seen the death screen; enable its buttons right away.
			((DeathScreenAccessor) deathScreen).replayed$setDelayTicker(19);
		}
	}

	private static String formatSeconds(double seconds) {
		int total = (int) Math.floor(seconds);
		return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60);
	}
}
