package com.jaymospowers.client.freerun.moves.mixin;

import com.jaymospowers.client.freerun.moves.RunMovesClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While Jump fills the charge jump's bar, it doesn't jump: the leap comes when it's let go (see RunMovesClient#tickCharge). Nor in a slide's bullet jump wind-up. */
@Mixin(LivingEntity.class)
abstract class ChargeJumpMixin {
	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$holdChargeJump(CallbackInfo ci) {
		// (Andy's movement picks) nor does Jump in a slide that winds up a bullet jump (BulletJumpClient#startCharge)
		if ((Object)this instanceof LocalPlayer player && (RunMovesClient.holdingCharge(player)
			|| com.jaymospowers.client.freerun.FreerunClient.move() == com.jaymospowers.freerun.Freerun.SLIDE
				&& com.jaymospowers.client.jump.BulletJumpClient.slideReady(player))) {
			ci.cancel();
		}
	}
}
