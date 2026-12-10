package com.jaymoskitchen.pw.client.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With the guard key held, the wheel steps the guard's stance (GuardLineScroll), not the hotbar. */
@Mixin(MouseHandler.class)
abstract class StanceScrollMixin {
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$stanceScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (com.jaymoskitchen.pw.client.combat.GuardLineScroll.scroll(yOffset)) {
			ci.cancel();
		}
	}
}
