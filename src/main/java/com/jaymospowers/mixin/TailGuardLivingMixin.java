package com.jaymospowers.mixin;

import com.jaymospowers.combat.tail.TailPassives;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** {@link TailPassives#guard}: a tailed fighter's tail catches a blow from the side or behind while they guard. */
@Mixin(value = LivingEntity.class, priority = 960)
abstract class TailGuardLivingMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$tailGuard(float damage, @Local(argsOnly = true) DamageSource source) {
		return TailPassives.guard((LivingEntity) (Object) this, source, damage);
	}
}
