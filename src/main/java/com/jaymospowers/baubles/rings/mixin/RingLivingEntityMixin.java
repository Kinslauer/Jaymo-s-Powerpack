package com.jaymospowers.baubles.rings.mixin;

import com.jaymospowers.baubles.rings.RingEffects;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The rings of power in a fight ({@link RingEffects#damage}), and how far off the Shadow King's wearer is noticed. */
@Mixin(LivingEntity.class)
abstract class RingLivingEntityMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$ringDamage(float damage, @Local(argsOnly = true) DamageSource source) {
		return RingEffects.damage((LivingEntity) (Object) this, source, damage);
	}

	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double jaymospowers$ringShadow(double seen, ServerLevel level, Entity targeting) {
		return seen * RingEffects.noticed((LivingEntity) (Object) this, level, targeting);
	}
}
