package com.jaymospowers.mixin;

import com.jaymospowers.soulslike.SoulsArms;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A Soulslike weapon's own added damage on its holder's strikes (soulslike.SoulsArms#hurt). */
@Mixin(LivingEntity.class)
abstract class SoulsHurtMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$soulsBonus(float damage, @Local(argsOnly = true) DamageSource source) {
		return SoulsArms.hurt((LivingEntity) (Object) this, source, damage);
	}
}
