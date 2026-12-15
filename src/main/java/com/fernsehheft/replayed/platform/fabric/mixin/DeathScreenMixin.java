package com.fernsehheft.replayed.platform.fabric.mixin;

import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a "Rewatch Death" button below the vanilla respawn buttons. It becomes active as soon as
 * the replay of this death is ready. The vanilla buttons are left untouched, so respawning always
 * works the normal way.
 */
@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin extends Screen {
	@Unique
	private Button replayed$rewatchButton;

	protected DeathScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void replayed$addRewatchButton(CallbackInfo ci) {
		replayed$rewatchButton = null;
		ReplayedFabricClient mod = ReplayedFabricClient.get();
		if (mod == null || mod.config().replayMode == ReplayMode.OFF) {
			return;
		}
		replayed$rewatchButton = addRenderableWidget(Button.builder(
						Component.translatable("replayed.button.rewatch"),
						button -> {
							Replay replay = mod.replayForCurrentDeath();
							if (replay != null) {
								mod.controller().play(replay, (DeathScreen) (Object) this);
							}
						})
				.bounds(width / 2 - 100, height / 4 + 120, 200, 20)
				.build());
		replayed$rewatchButton.active = mod.replayForCurrentDeath() != null;
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void replayed$updateRewatchButton(CallbackInfo ci) {
		if (replayed$rewatchButton != null) {
			replayed$rewatchButton.active = ReplayedFabricClient.get().replayForCurrentDeath() != null;
		}
	}
}
