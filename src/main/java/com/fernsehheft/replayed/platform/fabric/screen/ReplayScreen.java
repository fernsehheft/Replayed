package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.ReplayedCore;
import com.fernsehheft.replayed.core.playback.PlaybackTimeline;
import com.fernsehheft.replayed.platform.fabric.playback.ReplayController;
import com.fernsehheft.replayed.platform.fabric.playback.ReplaySession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Overlay shown while a replay plays. It keeps the world visible (no background blur), shows the
 * death message and the playback position, and blocks normal game input while open.
 *
 * <p>Closing the screen always stops the replay and returns to the screen it was opened from,
 * usually the death screen, so respawning is never blocked.
 */
public class ReplayScreen extends Screen {
	/** How long the final frame stays visible before the screen closes itself. */
	private static final int END_HOLD_TICKS = 40;

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int DEATH_RED = 0xFFFF5555;
	private static final int BAR_BACKGROUND = 0x80000000;
	private static final int BAR_FILL = 0xFFE04040;

	private final ReplayController controller;
	private final ReplaySession session;
	private final Screen returnScreen;
	private int ticksAtEnd;

	public ReplayScreen(ReplayController controller, ReplaySession session, Screen returnScreen) {
		super(Component.translatable("replayed.screen.title"));
		this.controller = controller;
		this.session = session;
		this.returnScreen = returnScreen;
	}

	@Override
	public void tick() {
		if (session.timeline().isFinished()) {
			if (++ticksAtEnd >= END_HOLD_TICKS) {
				onClose();
			}
		} else {
			ticksAtEnd = 0;
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		int centerX = width / 2;

		graphics.drawCenteredString(font, title, centerX, 12, GRAY);
		graphics.drawCenteredString(font, Component.literal(session.replay().death().message()), centerX, 26, DEATH_RED);

		PlaybackTimeline timeline = session.timeline();
		int barWidth = Math.min(300, width - 40);
		int barLeft = centerX - barWidth / 2;
		int barTop = height - 30;
		graphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 4, BAR_BACKGROUND);
		graphics.fill(barLeft, barTop, barLeft + (int) Math.round(barWidth * timeline.progress()), barTop + 4, BAR_FILL);

		double deathProgress = timeline.lastFrame() == 0 ? 1.0 : (double) session.replay().deathFrame() / timeline.lastFrame();
		int deathX = barLeft + (int) Math.round(barWidth * deathProgress);
		graphics.fill(deathX - 1, barTop - 2, deathX + 1, barTop + 6, WHITE);

		String time = formatSeconds(timeline.position() / ReplayedCore.TICKS_PER_SECOND) + " / " + formatSeconds((double) timeline.lastFrame() / ReplayedCore.TICKS_PER_SECOND)
				+ "   " + formatSpeed(timeline.speed());
		graphics.drawCenteredString(font, Component.literal(time), centerX, barTop + 9, WHITE);
		graphics.drawString(font, Component.translatable("replayed.screen.close_hint"), 6, height - 12, GRAY);
	}

	/** Keep the world fully visible: no blur and no dark gradient behind the overlay. */
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		controller.stop(session);
		minecraft.setScreen(returnScreen);
	}

	/** Called whenever this screen is replaced, including by other mods or disconnects. */
	@Override
	public void removed() {
		controller.stop(session);
	}

	private static String formatSeconds(double seconds) {
		int total = (int) Math.floor(seconds);
		return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60);
	}

	private static String formatSpeed(float speed) {
		return (speed == Math.floor(speed) ? String.valueOf((int) speed) : String.valueOf(speed)) + "x";
	}
}
