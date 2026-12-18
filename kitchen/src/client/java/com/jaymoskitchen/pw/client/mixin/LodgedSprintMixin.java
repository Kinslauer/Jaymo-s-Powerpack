package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.armory.Lodged;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A blade stuck in a leg ({@link Lodged#inLeg}, synced) stops a sprint on your own client too, so it never starts and snaps back. */
@Mixin(LocalPlayer.class)
abstract class LodgedSprintMixin {
	@Inject(method = "isSprintingPossible", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$bladeInLeg(boolean allowedInWater, CallbackInfoReturnable<Boolean> cir) {
		if (Lodged.inLeg((LocalPlayer) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
