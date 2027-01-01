package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: a symbiote's suit takes the form a case asks for (in play its place and its tier decide). */
@Pseudo
@Mixin(targets = "com.jaymospowers.client.power.web.model.SymbioteMutationResolver", remap = false)
abstract class ForcedSuitMixin {
	@Inject(method = "resolveForPlayer", at = @At("HEAD"), cancellable = true, require = 0)
	private static void flesh$form(final CallbackInfoReturnable<Object> cir) {
		if (Force.suit != null) {
			cir.setReturnValue(Force.suit);
		}
	}
}
