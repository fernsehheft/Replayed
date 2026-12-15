package com.fernsehheft.replayed.platform.fabric.mixin;

import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access to private death screen state. */
@Mixin(DeathScreen.class)
public interface DeathScreenAccessor {
	/** The death message (fallback when no death packet was seen). */
	@Accessor("causeOfDeath")
	Component replayed$getCauseOfDeath();

	/**
	 * The vanilla screen keeps its buttons disabled for the first second after opening. When
	 * returning from a replay that second has long passed, so the delay is shortened.
	 */
	@Accessor("delayTicker")
	void replayed$setDelayTicker(int ticks);
}
