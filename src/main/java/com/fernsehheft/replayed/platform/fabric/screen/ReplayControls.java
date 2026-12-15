package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.playback.PlaybackTimeline;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Minimal playback controls along the bottom edge: restart, play/pause, speed, camera, save and a thin
 * timeline that can be clicked and dragged.
 *
 * <p>The controls are hidden while the replay plays undisturbed and fade in when the mouse moves,
 * like in a video player. They stay visible while paused or while the mouse is over them.
 */
final class ReplayControls {
	/** Ticks of mouse inactivity before the controls fade out. */
	private static final int HIDE_AFTER_TICKS = 50;
	private static final float FADE_PER_TICK = 0.2F;

	private static final int TEXT = 0xFFFFFF;
	private static final int HOVER = 0xFFD45A;
	private static final int TRACK = 0x60FFFFFF;
	private static final int PLAYED = 0xFFE04848;

	private final Font font;
	private final ReplaySession session;

	private float visibility;
	private float previousVisibility;
	private int idleTicks = HIDE_AFTER_TICKS;
	private boolean dragging;
	private boolean wasPausedBeforeDrag;

	// Layout, recomputed in layout().
	private int rowY;
	private int trackLeft;
	private int trackRight;
	private int trackY;
	private final Hit restart = new Hit();
	private final Hit playPause = new Hit();
	private final Hit speed = new Hit();
	private final Hit camera = new Hit();
	private final Hit save = new Hit();

	ReplayControls(Font font, ReplaySession session) {
		this.font = font;
		this.session = session;
	}

	void layout(int width, int height, int bottomBarHeight) {
		int barHeight = Math.max(bottomBarHeight, 22);
		rowY = height - barHeight + (barHeight - font.lineHeight) / 2 + 1;
		trackY = height - barHeight - 3;
		trackLeft = 8;
		trackRight = width - 8;
	}

	void tick(boolean mouseOverControls) {
		previousVisibility = visibility;
		idleTicks++;
		boolean show = idleTicks < HIDE_AFTER_TICKS || dragging || mouseOverControls || session.timeline().isPaused();
		visibility = Math.max(0.0F, Math.min(1.0F, visibility + (show ? FADE_PER_TICK : -FADE_PER_TICK)));
	}

	/** Shows the controls again; call on mouse movement and on any playback key. */
	void wakeUp() {
		idleTicks = 0;
	}

	boolean isVisible() {
		return visibility > 0.05F;
	}

	float visibility(float partialTick) {
		return previousVisibility + (visibility - previousVisibility) * partialTick;
	}

	boolean isOver(double mouseX, double mouseY) {
		return mouseY >= trackY - 6;
	}

	void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		float alpha = visibility(partialTick);
		if (alpha <= 0.02F) {
			return;
		}
		PlaybackTimeline timeline = session.timeline();

		// Timeline: a hairline that gets thicker while hovered or dragged.
		boolean overTrack = dragging || (mouseY >= trackY - 4 && mouseY <= trackY + 5 && mouseX >= trackLeft && mouseX <= trackRight);
		int thickness = overTrack ? 3 : 1;
		int top = trackY - thickness / 2;
		int played = trackLeft + (int) Math.round((trackRight - trackLeft) * timeline.progress());
		graphics.fill(trackLeft, top, trackRight, top + thickness, scaleAlpha(TRACK, alpha));
		graphics.fill(trackLeft, top, played, top + thickness, scaleAlpha(PLAYED, alpha));
		int death = trackLeft + (int) Math.round((trackRight - trackLeft)
				* (timeline.lastFrame() == 0 ? 1.0 : (double) session.replay().deathFrame() / timeline.lastFrame()));
		graphics.fill(death, top - 2, death + 1, top + thickness + 2, scaleAlpha(0xFFFFFFFF, alpha));
		if (overTrack) {
			graphics.fill(played - 2, trackY - 3, played + 2, trackY + 4, scaleAlpha(0xFFFFFFFF, alpha));
		}

		// Buttons, laid out left to right as plain text so the overlay stays quiet.
		int x = 8;
		x = drawButton(graphics, restart, Component.literal("\u23EE"), x, mouseX, mouseY, alpha) + 10;
		x = drawButton(graphics, playPause, Component.literal(timeline.isPaused() || timeline.isFinished() ? "\u25B6" : "\u275A\u275A"),
				x, mouseX, mouseY, alpha) + 10;
		x = drawButton(graphics, speed, Component.literal(formatSpeed(timeline.speed())), x, mouseX, mouseY, alpha) + 14;
		x = drawButton(graphics, camera, cameraLabel(), x, mouseX, mouseY, alpha) + 14;
		boolean saved = ReplayedFabricClient.get().storage().isSaved(session.replay());
		drawButton(graphics, save, Component.translatable(saved ? "replayed.controls.saved" : "replayed.controls.save"),
				x, mouseX, mouseY, saved ? alpha * 0.6F : alpha);
	}

	private Component cameraLabel() {
		CameraMode selected = session.cameraMode();
		Component name = Component.translatable("replayed.camera." + selected.id());
		if (session.effectiveCameraMode() != selected) {
			// Killer camera without a killer (yet): show which camera is used instead.
			return Component.translatable("replayed.camera.fallback", name,
					Component.translatable("replayed.camera." + session.effectiveCameraMode().id()));
		}
		return Component.translatable("replayed.camera.label", name);
	}

	private int drawButton(GuiGraphics graphics, Hit hit, Component label, int x, int mouseX, int mouseY, float alpha) {
		int w = font.width(label);
		hit.set(x - 3, rowY - 3, x + w + 3, rowY + font.lineHeight + 2);
		int color = hit.contains(mouseX, mouseY) ? HOVER : TEXT;
		graphics.drawString(font, label, x, rowY, TransitionRenderer.argb(alpha, color), true);
		return x + w;
	}

	/** Handles a click; returns {@code true} if a control was hit. */
	boolean mouseClicked(double mouseX, double mouseY) {
		wakeUp();
		if (!isVisible()) {
			return false;
		}
		PlaybackTimeline timeline = session.timeline();
		if (restart.contains(mouseX, mouseY)) {
			session.restart();
			return true;
		}
		if (playPause.contains(mouseX, mouseY)) {
			togglePause();
			return true;
		}
		if (speed.contains(mouseX, mouseY)) {
			timeline.cycleSpeed();
			return true;
		}
		if (camera.contains(mouseX, mouseY)) {
			session.setCameraMode(session.cameraMode().next());
			return true;
		}
		if (save.contains(mouseX, mouseY)) {
			ReplayedFabricClient.get().storage().saveAsync(session.replay(), true);
			return true;
		}
		if (mouseY >= trackY - 5 && mouseY <= trackY + 6 && mouseX >= trackLeft - 2 && mouseX <= trackRight + 2) {
			dragging = true;
			wasPausedBeforeDrag = timeline.isPaused();
			timeline.setPaused(true);
			scrubTo(mouseX);
			return true;
		}
		return false;
	}

	boolean mouseDragged(double mouseX) {
		if (dragging) {
			wakeUp();
			scrubTo(mouseX);
			return true;
		}
		return false;
	}

	boolean mouseReleased() {
		if (dragging) {
			dragging = false;
			session.timeline().setPaused(wasPausedBeforeDrag);
			return true;
		}
		return false;
	}

	void togglePause() {
		PlaybackTimeline timeline = session.timeline();
		if (timeline.isFinished()) {
			session.restart();
		} else {
			timeline.togglePaused();
		}
	}

	private void scrubTo(double mouseX) {
		double progress = (mouseX - trackLeft) / Math.max(1.0, trackRight - trackLeft);
		session.seek(Math.max(0.0, Math.min(1.0, progress)) * session.timeline().lastFrame());
	}

	private static String formatSpeed(float speed) {
		return (speed == Math.floor(speed) ? String.valueOf((int) speed) : String.valueOf(speed)) + "x";
	}

	private static int scaleAlpha(int argb, float factor) {
		int alpha = Math.round(((argb >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, factor)));
		return alpha << 24 | argb & 0xFFFFFF;
	}

	/** Clickable rectangle of a text button. */
	private static final class Hit {
		int left;
		int top;
		int right;
		int bottom;

		void set(int left, int top, int right, int bottom) {
			this.left = left;
			this.top = top;
			this.right = right;
			this.bottom = bottom;
		}

		boolean contains(double x, double y) {
			return x >= left && x < right && y >= top && y < bottom;
		}
	}
}
