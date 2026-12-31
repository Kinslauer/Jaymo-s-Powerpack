package com.jaymospowers.client.mixin;

import com.jaymospowers.client.hud.MessageLine;
import com.jaymospowers.client.hud.PlaceTitle;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every action-bar line that no earlier hook took (a hint goes on a card, a line waits over the black) goes to the one
 * message line ({@link MessageLine}), or, a place's name, to {@link PlaceTitle}. Vanilla keeps the line too.
 */
@Mixin(value = Hud.class, priority = 1200)
abstract class MessageLineOverlayMixin {
	@Inject(method = "setOverlayMessage", at = @At("TAIL"))
	private void jaymospowers$oneLine(Component message, boolean animateColor, CallbackInfo ci) {
		if (!PlaceTitle.take(message)) {
			MessageLine.offer(message);
		}
	}

	@Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$drawOneLine(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (MessageLine.running()) {
			MessageLine.draw(graphics, delta);
			ci.cancel();
		}
	}
}
