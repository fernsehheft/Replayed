package com.fernsehheft.replayed.platform.fabric.mixin;

import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks the two packets that describe a death.
 *
 * <p>Both handlers first re-schedule themselves onto the client thread, so injecting at
 * {@code TAIL} guarantees our code runs on the client thread with the packet already applied.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	/** Sent by the server for every damage an entity takes, including the final, lethal one. */
	@Inject(method = "handleDamageEvent", at = @At("TAIL"))
	private void replayed$onDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
		ReplayedFabricClient.get().deathTracker().onDamageEvent(packet);
	}

	/**
	 * Sent by the server whenever a player dies, whatever the cause. This is the same packet that
	 * opens the vanilla death screen, so it covers every death including /kill and the void.
	 */
	@Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
	private void replayed$onPlayerCombatKill(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
		ReplayedFabricClient.get().deathTracker().onCombatKill(packet);
	}
}
