package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.BareGuard;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** {@link BareGuard}: a blow from ahead meets raised bare fists. After {@code BlowsLivingMixin} has measured it. */
@Mixin(value = LivingEntity.class, priority = 950)
abstract class BareGuardLivingMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskitchen$bareGuard(float damage, @Local(argsOnly = true) DamageSource source) {
		return BareGuard.take((LivingEntity) (Object) this, source, damage);
	}
}
