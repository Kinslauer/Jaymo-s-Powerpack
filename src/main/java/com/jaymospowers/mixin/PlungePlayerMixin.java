package com.jaymospowers.mixin;

import com.jaymospowers.mortal.AirCombo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class PlungePlayerMixin {
	@Inject(method = "getFlyingSpeed", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$slashControl(CallbackInfoReturnable<Float> cir) {
		double weight = AirCombo.slashWeight((Player)(Object)this);
		if (weight > 0) {
			cir.setReturnValue((float)(cir.getReturnValueF() * (1 - 0.7 * weight)));
		}
	}

	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$plungeImpact(CallbackInfoReturnable<Boolean> cir) {
		if ((Object)this instanceof ServerPlayer player && AirCombo.land(player)) {
			cir.setReturnValue(false);
		}
	}
}
