package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Shown instead of the vanilla death screen while the moment after the death is still being
 * recorded (about a second). The player sees their own death live, without any overlay; then the
 * replay takes over. The vanilla death screen only appears after the replay.
 *
 * <p>Escape skips straight to the death screen. If the replay does not arrive in time (it always
 * should), the death screen opens by itself, so respawning is never blocked.
 */
public class PendingReplayScreen extends Screen {
	/** Safety margin on top of the configured post-death recording time. */
	private static final int EXTRA_WAIT_TICKS = 60;

	private final DeathScreen deathScreen;
	private final int timeoutTicks;
	private int age;
	private boolean hidGui;
	private boolean previousHideGui;

	public PendingReplayScreen(DeathScreen deathScreen, int postDeathTicks) {
		super(Component.translatable("replayed.screen.title"));
		this.deathScreen = deathScreen;
		this.timeoutTicks = postDeathTicks + EXTRA_WAIT_TICKS;
	}

	public DeathScreen deathScreen() {
		return deathScreen;
	}

	@Override
	protected void init() {
		if (!hidGui) {
			// Hide hotbar and hearts for a clean view; restored in removed().
			previousHideGui = minecraft.options.hideGui;
			minecraft.options.hideGui = true;
			hidGui = true;
		}
	}

	@Override
	public void tick() {
		if (++age > timeoutTicks) {
			minecraft.setScreen(deathScreen);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			ReplayedFabricClient.get().skipAutoplay();
			minecraft.setScreen(deathScreen);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		if (hidGui) {
			minecraft.options.hideGui = previousHideGui;
			hidGui = false;
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		// Nothing: the world is the show.
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
