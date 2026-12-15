package com.fernsehheft.replayed.platform.fabric.mixin;

import com.fernsehheft.replayed.platform.fabric.playback.GhostRegistry;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a replay is playing, hides the live entities that the replay shows as ghosts (players,
 * mobs, projectiles, items), so the recorded scene is not mixed with the current one.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void replayed$hideDuringReplay(Entity entity, Frustum frustum, double camX, double camY, double camZ,
			CallbackInfoReturnable<Boolean> cir) {
		if (GhostRegistry.shouldHide(entity)) {
			cir.setReturnValue(false);
		}
	}
}
