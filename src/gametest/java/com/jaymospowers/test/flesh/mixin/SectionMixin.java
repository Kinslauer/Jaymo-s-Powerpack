package com.jaymospowers.test.flesh.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test-only: a body is drawn wherever it is. The game leaves out one in a part of the world it hasn't built for drawing yet, and a film
 * goes from picture to picture too fast for that: a flying dragon was gone for as long as it took, each time it came into the next sixteen blocks.
 */
@Mixin(LevelRenderer.class)
abstract class SectionMixin {
	@Inject(method = "isSectionCompiledAndVisible", at = @At("HEAD"), cancellable = true)
	private void flesh$always(final CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(true);
	}
}
