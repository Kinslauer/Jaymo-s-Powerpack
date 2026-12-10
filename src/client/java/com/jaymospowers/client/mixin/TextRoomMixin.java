package com.jaymospowers.client.mixin;

import com.jaymospowers.client.packlook.TextRoom;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A line of text on our screens that would run past its panel's edge slides inside the panel instead ({@link TextRoom}).
 * Every text overload ends in this one, so one hook sees them all.
 */
@Mixin(GuiGraphicsExtractor.class)
public class TextRoomMixin {
	@Inject(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$keepInsideThePanel(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow, CallbackInfo ci) {
		if (text != null && TextRoom.fit((GuiGraphicsExtractor)(Object)this, font, text, x, y, color, shadow)) {
			ci.cancel();
		}
	}

	@Inject(method = "extractDeferredElements", at = @At("HEAD"))
	private void jaymospowers$roomsEndWithTheScreen(CallbackInfo ci) {
		TextRoom.clear();
	}
}
