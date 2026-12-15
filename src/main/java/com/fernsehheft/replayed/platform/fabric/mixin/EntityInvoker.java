package com.fernsehheft.replayed.platform.fabric.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes the protected shared-flag accessors (on fire, crouching, sprinting, gliding, ...). */
@Mixin(Entity.class)
public interface EntityInvoker {
	@Invoker("getSharedFlag")
	boolean replayed$getSharedFlag(int flag);

	@Invoker("setSharedFlag")
	void replayed$setSharedFlag(int flag, boolean value);
}
