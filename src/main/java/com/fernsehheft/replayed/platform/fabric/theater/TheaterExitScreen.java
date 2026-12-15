package com.fernsehheft.replayed.platform.fabric.theater;

import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.network.chat.Component;

/**
 * Screen the replay returns to when it was played in the theater. Opening it asks the theater to
 * leave the temporary world; the actual disconnect happens at the end of the tick.
 */
public class TheaterExitScreen extends GenericMessageScreen {
	private final ReplayTheater theater;

	TheaterExitScreen(ReplayTheater theater) {
		super(Component.translatable("replayed.theater.leaving"));
		this.theater = theater;
	}

	@Override
	protected void init() {
		super.init();
		theater.requestExit();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}
}
