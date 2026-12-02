package com.jaymospowers.mixin;

import com.jaymospowers.aether.cloudsea.SkyDrift;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A drifting player (SkyDrift) falls under gravity as light as Slow Falling's, with no effect to show for it. */
@Mixin(LivingEntity.class)
abstract class SkyDriftGravityMixin {
	@Inject(method = "getEffectiveGravity", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$driftGravity(CallbackInfoReturnable<Double> cir) {
		if ((Object)this instanceof Player player && SkyDrift.drifting(player) && cir.getReturnValueD() > SkyDrift.GRAVITY) {
			cir.setReturnValue(SkyDrift.GRAVITY);
		}
	}
}
