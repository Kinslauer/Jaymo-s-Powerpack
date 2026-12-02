package com.jaymospowers.mixin;

import com.jaymospowers.combat.GuardStances;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A raised guard on a line of its own stops all of a blow on that line and little of one on the line it leaves open ({@link GuardStances#blocked}). */
@Mixin(LivingEntity.class)
abstract class GuardStanceBlockMixin {
	@ModifyReturnValue(method = "applyItemBlocking", at = @At("RETURN"))
	private float jaymospowers$guardLine(float blocked, @Local(argsOnly = true) DamageSource source, @Local(argsOnly = true) float damage) {
		return GuardStances.blocked((LivingEntity) (Object) this, source, damage, blocked);
	}
}
