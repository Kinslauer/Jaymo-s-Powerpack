package com.jaymospowers.mixin;

import com.jaymospowers.core.LandUnder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A player whose land isn't made yet waits for it on their own, not with the whole server (see LandUnder). The game does
 * the same for spectators, but asks a check that is already true of land only planned.
 */
@Mixin(ServerPlayer.class)
abstract class LandUnderTickMixin {
	@WrapOperation(method = "doTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;tick()V"))
	private void jaymospowers$landUnder(ServerPlayer self, Operation<Void> original) {
		LandUnder.letGo(self);
		if (LandUnder.made(self.level(), self.getBoundingBox())) {
			original.call(self);
		} else {
			LandUnder.ask(self);
		}
	}
}
