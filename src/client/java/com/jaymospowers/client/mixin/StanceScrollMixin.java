package com.jaymospowers.client.mixin;

import com.jaymospowers.client.StanceScroll;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.18.57) Sneak + the wheel steps through the stances, not the hotbar (see StanceScroll). */
@Mixin(MouseHandler.class)
abstract class StanceScrollMixin {
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$stanceScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
		// aiming down a gun's sights, the wheel is the scope's zoom (GunHandling), before the stances or the hotbar
		// with the guard key held, the wheel steps the guard's stance (GuardLineScroll), before anything else
		if (com.jaymospowers.client.combat.GuardLineScroll.scroll(yOffset) || com.jaymospowers.client.armory.GunHandling.scroll(yOffset)
			// zoomed in through the nanite visor, it picks 2, 4 or 8 times (VisorZoom): Sneak is held for the zoom, not a stance
			|| com.jaymospowers.client.power.nanite.look.VisorZoom.scroll(yOffset) || StanceScroll.scroll(yOffset)) {
			ci.cancel();
		}
	}
}
