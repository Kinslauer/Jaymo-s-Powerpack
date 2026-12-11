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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.input.KeyEvent;

/**
 * Open chat lets a mouse drag turn your view ({@link ChatLook#drag}) and marks new lines below while you're scrolled
 * back ({@link ChatLook#mark}); F1 hides and shows the HUD as in play, and while it's hidden the chat lines aren't
 * drawn or clickable, only the typing box. Not in bed: the bed's chat screen has its own drag, the look around the bed (Kingdoms'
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

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$hideHud(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (this.minecraft != null && this.minecraft.options.keyToggleGui.matches(event)) {
			this.minecraft.gui.hud.toggle();
			cir.setReturnValue(true);
		}
	}

	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"))
	private boolean jaymoskitchen$drawLines(ChatComponent chat, GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY,
		ChatComponent.DisplayMode mode, boolean insertions) {
		return !ChatLook.hidden();
	}

	@WrapWithCondition(method = "mouseClicked", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"))
	private boolean jaymoskitchen$clickLines(ChatComponent chat, ActiveTextCollector collector, int screenHeight, int ticks,
		ChatComponent.DisplayMode mode) {
		return !ChatLook.hidden();
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskitchen$newLinesMark(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		ChatLook.mark(graphics, this.font, this.height);
	}
}
