package com.jaymospowers.client.power.nanite.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A mob copy's stand-in shares the player's walk and arm-swing animations (the very same objects), so the
 * copied mob's legs and arms move exactly when and how the player's would.
 */
@Mixin(LivingEntity.class)
public interface LivingAnimationAccessor {
	@Mutable
	@Accessor("walkAnimation")
	void nanotech$setWalkAnimation(WalkAnimationState walk);

	@Accessor("swingState")
	LivingEntity.SwingState nanotech$swingState();

	@Mutable
	@Accessor("swingState")
	void nanotech$setSwingState(LivingEntity.SwingState swing);
}
