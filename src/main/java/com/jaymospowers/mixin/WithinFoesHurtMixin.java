package com.jaymospowers.mixin;

import com.jaymospowers.core.within.WithinFoes;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A Within opponent's blow lands at its share and never takes anyone under a quarter of their health ({@link WithinFoes#dealt}). */
@Mixin(LivingEntity.class)
abstract class WithinFoesHurtMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$withinFoe(float damage, @Local(argsOnly = true) DamageSource source) {
		return WithinFoes.dealt((LivingEntity) (Object) this, source, damage);
	}
}
