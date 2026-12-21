package com.jaymospowers.mixin;

import com.jaymospowers.mortal.AirCombo;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class AirSlashMixin {
	@Inject(method = "getEffectiveGravity", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$slashGravity(CallbackInfoReturnable<Double> cir) {
		if ((Object)this instanceof Player player) {
			double weight = AirCombo.slashWeight(player);
			if (weight > 0) {
				cir.setReturnValue(cir.getReturnValueD() * (1 - 0.9 * weight));
			}
		}
	}

	@ModifyVariable(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
		at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double jaymospowers$slashKnockback(double power) {
		return (Object)this instanceof Player player ? power * (1 - 0.8 * AirCombo.slashWeight(player)) : power;
	}
}
