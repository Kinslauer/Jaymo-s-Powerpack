package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: a player wears the one bauble a case asks for. */
@Pseudo
@Mixin(targets = "com.jaymospowers.baubles.Baubles", remap = false)
abstract class ForcedBaubleMixin {
	@Inject(method = "looks", at = @At("HEAD"), cancellable = true, require = 0)
	private static void flesh$look(final CallbackInfoReturnable<Object> cir) {
		if (Force.bauble != null) {
			cir.setReturnValue(List.of(Force.bauble));
		}
	}
}
