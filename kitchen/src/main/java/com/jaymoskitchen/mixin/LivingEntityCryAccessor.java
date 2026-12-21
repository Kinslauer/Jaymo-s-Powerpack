package com.jaymoskitchen.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A body's own hurt cry, from outside it: the cry it gives as a part is torn off ({@code client.gore.blood.TearEffects}). */
@Mixin(LivingEntity.class)
public interface LivingEntityCryAccessor {
	@Invoker("getHurtSound")
	@Nullable SoundEvent jaymoskitchen$hurtSound(DamageSource source);
}
