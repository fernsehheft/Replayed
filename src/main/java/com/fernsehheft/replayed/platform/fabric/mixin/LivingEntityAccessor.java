package com.fernsehheft.replayed.platform.fabric.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes item-use state so ghosts can show drawn bows, eating, blocking with shields, ... */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Invoker("setLivingEntityFlag")
	void replayed$setLivingEntityFlag(int flag, boolean value);

	@Accessor("useItem")
	void replayed$setUseItem(ItemStack stack);

	@Accessor("useItemRemaining")
	void replayed$setUseItemRemaining(int ticks);
}
