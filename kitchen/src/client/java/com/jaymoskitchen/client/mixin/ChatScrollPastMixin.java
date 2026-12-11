package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.chat.ChatLook;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * With chat open, scrolling down carries on past the newest line (Andy, 2026-12-11: "you should be able to scroll
 * past any new messages so the screen is black"): the lines rise and leave by the top until the chat is empty, so the
 * world shows while you type or look round. Scrolling up brings them back first, then goes on into the older lines as
 * ever. {@link ChatLook#below} counts the empty rows at the bottom; closing chat or sending a line puts it back to 0.
 * A line that comes in while you've scrolled past joins at the edge, so an empty chat stays empty.
 */
@Mixin(ChatComponent.class)
abstract class ChatScrollPastMixin {
	@Shadow
	private int chatScrollbarPos;
	@Shadow
	private boolean newMessageSinceScroll;

	@Shadow
	public abstract int getLinesPerPage();

	@Shadow
	public abstract boolean isChatFocused();

	@Shadow
	public abstract void scrollChat(int dir);

	@Inject(method = "scrollChat", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$scrollPast(int dir, CallbackInfo ci) {
		if (!this.isChatFocused()) {
			return;
		}
		int below = ChatLook.below();
		if (dir < 0 && this.chatScrollbarPos + dir < 0) {
			// down past the newest line: what's left of the step empties rows at the bottom
			int past = -(this.chatScrollbarPos + dir);
			this.chatScrollbarPos = 0;
			this.newMessageSinceScroll = false;
			ChatLook.below(Math.min(this.getLinesPerPage(), below + past));
			ci.cancel();
		} else if (dir > 0 && below > 0) {
			// up: the emptied rows fill back first, the rest of the step scrolls into the older lines
			ChatLook.below(Math.max(0, below - dir));
			ci.cancel();
			if (dir > below) {
				this.scrollChat(dir - below);
			}
		}
	}

	@Inject(method = "resetChatScroll", at = @At("TAIL"))
	private void jaymoskitchen$backToNewest(CallbackInfo ci) {
		ChatLook.below(0);
	}

	/** As many fewer lines drawn as rows emptied... */
	@ModifyExpressionValue(method = "forEachLine", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;getLinesPerPage()I"))
	private int jaymoskitchen$fewerRows(int perPage) {
		return this.isChatFocused() ? Math.max(0, perPage - ChatLook.below()) : perPage;
	}

	/** ...and each drawn that many rows higher. */
	@ModifyArg(method = "forEachLine", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent$LineConsumer;accept(Lnet/minecraft/client/multiplayer/chat/GuiMessage$Line;IF)V"),
		index = 1)
	private int jaymoskitchen$raised(int row) {
		return this.isChatFocused() ? row + ChatLook.below() : row;
	}
}
