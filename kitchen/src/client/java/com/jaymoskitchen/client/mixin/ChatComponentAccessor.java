package com.jaymoskitchen.client.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far back the chat is scrolled, and whether lines came in since (for ChatLook's "new lines below" mark). */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
	@Accessor("chatScrollbarPos")
	int jaymoskitchen$scrollPos();

	@Accessor("newMessageSinceScroll")
	boolean jaymoskitchen$newSinceScroll();
}
