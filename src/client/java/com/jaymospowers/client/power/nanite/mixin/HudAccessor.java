package com.jaymospowers.client.power.nanite.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the message above the hotbar, so the form label only ever clears itself, never someone else's message. */
@Mixin(Hud.class)
public interface HudAccessor {
	@Accessor("overlayMessageString")
	@Nullable Component nanotech$getOverlayMessage();

	@Accessor("overlayMessageTime")
	int nanotech$getOverlayMessageTime();

	@Accessor("overlayMessageTime")
	void nanotech$setOverlayMessageTime(int time);
}
