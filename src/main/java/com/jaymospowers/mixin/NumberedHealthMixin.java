package com.jaymospowers.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Health and golden hearts are always a number. A last blow is as large as a number can be; made any larger on its way it is
 * endless, and endless less endless is no number, which the game then writes as their golden hearts. It stays with them, and
 * is saved. Whoever got up again after that (a player who wakes, a villager brought back) had every scratch for a last blow,
 * from full health, or health that was no number itself, which neither runs out nor mends. Mended as they're read from a
 * save, too.
 */
@Mixin(LivingEntity.class)
abstract class NumberedHealthMixin {
	@ModifyVariable(method = "internalSetAbsorptionAmount", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$numberedHearts(float amount) {
		return Float.isNaN(amount) ? 0.0F : amount;
	}

	@ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$numberedHealth(float health) {
		if (!Float.isNaN(health)) {
			return health;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		float had = self.getHealth();
		return Float.isNaN(had) ? self.getMaxHealth() : had;
	}
}
