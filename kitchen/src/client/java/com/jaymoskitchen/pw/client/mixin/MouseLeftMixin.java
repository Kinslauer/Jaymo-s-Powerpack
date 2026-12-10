package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.ExpressionBuild;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps whether the left mouse button is held, for an expression built with the mouse (ExpressionBuild). */
@Mixin(MouseHandler.class)
abstract class MouseLeftMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void jaymoskitchen$leftHeld(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (info.isLeftMouse()) {
			ExpressionBuild.leftDown = action != 0;
		}
	}
}
