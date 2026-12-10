package com.jaymospowers.power.nanite.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets a mob copy borrow the copied mob's own sounds (hurt and death). */
@Mixin(LivingEntity.class)
public interface LivingEntitySoundsInvoker {
	@Invoker("getHurtSound")
	@Nullable SoundEvent nanotech$hurtSound(DamageSource source);

	@Invoker("getDeathSound")
	@Nullable SoundEvent nanotech$deathSound();
}
