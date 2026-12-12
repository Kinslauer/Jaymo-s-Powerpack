package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.finisher.ExecutionCamera;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the execution camera films ({@link ExecutionCamera}) the whole HUD is left out, every mod's piece of it too, and
 * the black bars drawn instead; they slide back out over the HUD after.
 */
@Mixin(Hud.class)
abstract class ExecutionHudMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$clearForExecution(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		if (ExecutionCamera.running()) {
			ExecutionCamera.drawBars(graphics);
			ci.cancel();
		}
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskitchen$barsOut(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		ExecutionCamera.drawBars(graphics);
	}
}
