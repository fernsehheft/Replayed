package com.fernsehheft.replayed.platform.fabric.mixin;

import com.fernsehheft.replayed.platform.fabric.playback.GhostRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ghost entities are driven entirely by recorded frames. Skipping their vanilla tick prevents any
 * client-side simulation (physics, AI animations, death particles, sounds) from interfering.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void replayed$skipGhostTick(Entity entity, CallbackInfo ci) {
		if (GhostRegistry.isGhost(entity)) {
			ci.cancel();
		}
	}
}
