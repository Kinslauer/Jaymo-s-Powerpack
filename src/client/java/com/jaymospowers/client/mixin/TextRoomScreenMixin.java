package com.jaymospowers.client.mixin;

import com.jaymospowers.client.packlook.TextRoom;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A screen starts with no panels noted, so the HUD's panels under it never bound the screen's text ({@link TextRoom}). */
@Mixin(Screen.class)
public class TextRoomScreenMixin {
	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
	private void jaymospowers$freshRooms(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		TextRoom.clear();
	}
}
