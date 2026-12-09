package com.jaymospowers.mixin;

import com.jaymospowers.power.gravity.GravityPower;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Power parity 4 (Andy's pick, "Hit them while they float"): blows on a creature held by Gravity's Lift don't knock it
 * out of the hold. It takes no knockback while it's lifted, so a string lands on it where it hangs.
 */
@Mixin(LivingEntity.class)
abstract class LiftedStillMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$liftedStill(double power, double xd, double zd, DamageSource source, float damage, boolean comesFromEffect,
		CallbackInfo ci) {
		if (((LivingEntity)(Object)this).getAttached(GravityPower.LIFTED) != null) {
			ci.cancel();
		}
	}
}
