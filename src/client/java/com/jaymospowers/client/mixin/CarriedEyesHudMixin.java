package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.CarriedEyes;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carried off out cold and coming to ({@link CarriedEyes}): the whole HUD is left out until they're set down, every mod's
 * piece of it too (Andy's pick: "Hidden until you're set down"), and the lids, the blur and the line drawn instead.
 */
@Mixin(Hud.class)
abstract class CarriedEyesHudMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$carriedEyes(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics,
		@Local(argsOnly = true) DeltaTracker delta) {
		if (CarriedEyes.active()) {
			CarriedEyes.draw(graphics, delta);
			ci.cancel();
		}
	}
}
