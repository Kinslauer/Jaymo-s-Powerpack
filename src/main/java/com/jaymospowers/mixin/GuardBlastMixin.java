package com.jaymospowers.mixin;

import com.jaymospowers.fight.Guard;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A guard raised at a blast takes some of it ({@link Guard#againstBlast}). */
@Mixin(LivingEntity.class)
abstract class GuardBlastMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$guardBlast(float damage, @Local(argsOnly = true) DamageSource source) {
		return Guard.againstBlast((LivingEntity) (Object) this, source, damage);
	}
}
