package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.hud.MessageLine;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Without Jaymo's Powers (Vanilla+), every action-bar line goes to Kitchen's copy of the one message line ({@link MessageLine}). */
@Mixin(value = Hud.class, priority = 1200)
abstract class MessageLineOverlayMixin {
	@Inject(method = "setOverlayMessage", at = @At("TAIL"))
	private void jaymoskitchen$oneLine(Component message, boolean animateColor, CallbackInfo ci) {
		if (MessageLine.running()) {
			MessageLine.offer(message);
		}
	}

	@Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$drawOneLine(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (MessageLine.running()) {
			MessageLine.draw(graphics, delta);
			ci.cancel();
		}
	}
}
