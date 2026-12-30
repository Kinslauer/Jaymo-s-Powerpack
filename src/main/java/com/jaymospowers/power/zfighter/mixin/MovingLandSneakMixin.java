package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sneaking on land that moves ({@link LandPiece}) you can walk about, and stop at its edge. */
@Mixin(Player.class)
abstract class MovingLandSneakMixin {
	@Inject(method = "canFallAtLeast", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$landHolds(double dx, double dz, double down, CallbackInfoReturnable<Boolean> cir) {
		if (LandPiece.holds((Player) (Object) this, dx, dz, down) || LandHand.holds((Player) (Object) this, dx, dz, down)) {
			cir.setReturnValue(false);
		}
	}
}
