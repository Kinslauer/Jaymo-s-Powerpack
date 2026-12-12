package com.jaymoskitchen.pw.client.mixin.camera;

import com.jaymoskitchen.pw.client.camera.ShoulderCamera;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The crosshair over the shoulder ({@link ShoulderCamera}): drawn (the game draws it only in first person) and moved to
 * where your aim from the eyes lands.
 */
@Mixin(Hud.class)
abstract class ShoulderCrosshairMixin {
	@Unique
	private boolean jaymoskitchen$shifted;

	@ModifyExpressionValue(method = "extractCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
	private boolean jaymoskitchen$shoulderCrosshair(boolean firstPerson) {
		return firstPerson || ShoulderCamera.active();
	}

	@Inject(method = "extractCrosshair", at = @At("HEAD"))
	private void jaymoskitchen$shiftCrosshair(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		jaymoskitchen$shifted = ShoulderCamera.active();
		if (jaymoskitchen$shifted) {
			float[] shift = ShoulderCamera.crosshairShift(Minecraft.getInstance(), graphics.guiWidth(), graphics.guiHeight());
			graphics.pose().pushMatrix();
			graphics.pose().translate(Math.round(shift[0]), Math.round(shift[1]));
		}
	}

	@Inject(method = "extractCrosshair", at = @At("RETURN"))
	private void jaymoskitchen$unshiftCrosshair(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		if (jaymoskitchen$shifted) {
			jaymoskitchen$shifted = false;
			graphics.pose().popMatrix();
		}
	}
}
