package com.fernsehheft.replayed.platform.fabric.mixin;

import com.fernsehheft.replayed.platform.fabric.playback.GhostRegistry;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ghost players use a random UUID (two entities in a level must not share one), so the vanilla
 * skin lookup by UUID would fail. Return the skin of the recorded player instead.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void replayed$ghostSkin(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin skin = GhostRegistry.skinOf((AbstractClientPlayer) (Object) this);
		if (skin != null) {
			cir.setReturnValue(skin);
		}
	}
}
