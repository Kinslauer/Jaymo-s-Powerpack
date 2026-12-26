package com.jaymospowers.mixin;

import com.jaymospowers.fight.AirFight;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Light gravity during Cleave's aerial slashes and plunge hang ({@link AirFight#gravityScale}). */
@Mixin(LivingEntity.class)
abstract class AirFightGravityMixin {
	@Inject(method = "getEffectiveGravity", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$airFightGravity(CallbackInfoReturnable<Double> cir) {
		if ((Object) this instanceof Player player) {
			double scale = AirFight.gravityScale(player);
			if (scale < 1.0) {
				cir.setReturnValue(cir.getReturnValueD() * scale);
			}
		}
	}
}
