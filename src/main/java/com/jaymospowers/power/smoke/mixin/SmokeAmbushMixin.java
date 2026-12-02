package com.jaymospowers.power.smoke.mixin;

import com.jaymospowers.power.smoke.SmokeAmbush;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A Smoke user's blow out of their smoke on someone who can't see them lands harder ({@link SmokeAmbush#scale}). */
@Mixin(LivingEntity.class)
abstract class SmokeAmbushMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$smokeUnseen(float damage, @Local(argsOnly = true) DamageSource source) {
		return SmokeAmbush.scale((LivingEntity) (Object) this, source, damage);
	}
}
