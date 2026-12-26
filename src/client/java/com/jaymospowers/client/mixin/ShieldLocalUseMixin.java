package com.jaymospowers.client.mixin;

import com.jaymospowers.fight.Shields;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your own client keeps its own word on what you're using, so it too must not raise a block on right click ({@link Shields#keyOnly}). */
@Mixin(LocalPlayer.class)
abstract class ShieldLocalUseMixin {
	@Inject(method = "startUsingItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$blockIsTheGuardKeys(InteractionHand hand, CallbackInfo ci) {
		if (Shields.keyOnly((LocalPlayer) (Object) this, hand)) {
			ci.cancel();
		}
	}
}
