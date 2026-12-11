package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.chat.ChatLook;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Open chat lets a mouse drag turn your view ({@link ChatLook#drag}) and marks new lines below while you're scrolled
 * back ({@link ChatLook#mark}). Not in bed: the bed's chat screen has its own drag, the look around the bed (Kingdoms'
 * InBedChatScreenMixin, which reaches this through super and then looks itself).
 */
@Mixin(ChatScreen.class)
abstract class ChatScreenLookMixin extends Screen {
	private ChatScreenLookMixin(Component title) {
		super(title);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		// selecting text in the typing box comes first
		if (super.mouseDragged(event, dx, dy)) {
			return true;
		}
		return !((Object) this instanceof InBedChatScreen) && ChatLook.drag(dx, dy);
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskitchen$newLinesMark(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		ChatLook.mark(graphics, this.font, this.height);
	}
}
