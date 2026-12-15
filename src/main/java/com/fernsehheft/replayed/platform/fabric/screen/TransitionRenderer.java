package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.config.TransitionStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Draws the full-screen transition effects. All methods take a "cover" amount from 0 to 1. */
final class TransitionRenderer {
	private TransitionRenderer() {
	}

	static void drawCover(GuiGraphics graphics, TransitionStyle style, float cover, int width, int height) {
		if (cover <= 0.0F) {
			return;
		}
		switch (style) {
			case FADE -> graphics.fill(0, 0, width, height, argb(cover, 0x000000));
			case FLASH -> graphics.fill(0, 0, width, height, argb(cover, 0xFFFFFF));
			case BLINK -> {
				// Eyelids: a curved feel comes from closing slightly faster in the middle third.
				int lid = Math.round(cover * (height / 2.0F + 1));
				graphics.fill(0, 0, width, lid, 0xFF000000);
				graphics.fill(0, height - lid, width, height, 0xFF000000);
			}
			default -> {
			}
		}
	}

	/**
	 * Tape rewind effect: scanlines, a cool tint, drifting tracking-noise bands and a rewind sign.
	 *
	 * @param strength  overall opacity of the effect, 0 to 1
	 * @param animation free-running time in ticks, drives the noise bands
	 */
	static void drawRewind(GuiGraphics graphics, Font font, float strength, float animation, int width, int height) {
		if (strength <= 0.0F) {
			return;
		}
		graphics.fill(0, 0, width, height, argb(0.18F * strength, 0x203060));
		int lineColor = argb(0.22F * strength, 0x000000);
		for (int y = 0; y < height; y += 3) {
			graphics.fill(0, y, width, y + 1, lineColor);
		}
		// Two noise bands rolling down the screen, like a worn VHS tape.
		for (int band = 0; band < 2; band++) {
			float position = (animation * (0.035F + band * 0.021F) + band * 0.47F) % 1.0F;
			int y = Math.round(position * height);
			int bandHeight = 3 + band * 2;
			graphics.fill(0, y, width, y + bandHeight, argb(0.25F * strength, 0xFFFFFF));
		}
		boolean blink = ((int) (animation / 6.0F)) % 2 == 0;
		if (blink) {
			graphics.drawString(font, Component.translatable("replayed.screen.rewind"), 12, 12, argb(strength, 0xFFFFFF), true);
		}
	}

	/** Letterbox bars of the given height, slid in by {@code amount}. */
	static void drawBars(GuiGraphics graphics, float amount, int barHeight, int width, int height) {
		int visible = Math.round(barHeight * amount);
		if (visible <= 0) {
			return;
		}
		graphics.fill(0, 0, width, visible, 0xFF000000);
		graphics.fill(0, height - visible, width, height, 0xFF000000);
	}

	static int argb(float alpha, int rgb) {
		int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
		return a << 24 | rgb & 0xFFFFFF;
	}
}
