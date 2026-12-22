package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.power.nanite.unbound.Unbound;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Unbound seeps through blocks: the game doesn't push it back out of one. */
@Mixin(LocalPlayer.class)
public abstract class UnboundPushOutMixin {
	@Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
	private void nanotech$unboundStaysIn(final double x, final double z, final CallbackInfo ci) {
		if (Unbound.on((LocalPlayer) (Object) this)) {
			ci.cancel();
		}
	}
}
