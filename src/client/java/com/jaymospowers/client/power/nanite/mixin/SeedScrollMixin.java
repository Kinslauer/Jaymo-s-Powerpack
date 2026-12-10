package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.seed.SeedClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The mouse wheel for Seed Nanites (see SeedClient): carrying something, it moves it nearer or farther; looking at your
 * own seeded water, it picks how much to lift. Otherwise it scrolls the hotbar as usual.
 */
@Mixin(MouseHandler.class)
public abstract class SeedScrollMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void nanotech$seedScroll(final long handle, final double xoffset, final double yoffset, final CallbackInfo ci) {
		if (handle == this.minecraft.getWindow().handle() && this.minecraft.gui.screen() == null && this.minecraft.player != null
			&& SeedClient.scroll(this.minecraft, yoffset != 0.0 ? yoffset : -xoffset)) {
			ci.cancel();
		}
	}
}
