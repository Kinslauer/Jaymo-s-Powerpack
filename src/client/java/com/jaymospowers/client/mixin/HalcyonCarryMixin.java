package com.jaymospowers.client.mixin;

import com.jaymospowers.aether.halcyon.HalcyonDeck;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Standing on Halcyon's back carries you with her as she swims, turns and rolls (the client moves its own player). */
@Mixin(LocalPlayer.class)
public abstract class HalcyonCarryMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void jaymospowers$halcyonCarry(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (!self.isPassenger()) {
			HalcyonDeck.carry(self);
		}
	}
}
