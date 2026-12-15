package com.fernsehheft.replayed.platform.fabric.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets ghosts reproduce the recorded limb swing exactly instead of deriving it from movement. */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
	@Accessor("speedOld")
	void replayed$setSpeedOld(float speedOld);

	@Accessor("speed")
	void replayed$setSpeed(float speed);

	@Accessor("position")
	void replayed$setPosition(float position);
}
