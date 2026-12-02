package com.jaymospowers.client.mixin;

import com.jaymospowers.client.SneakZoom;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zooming (Shift + Left Alt) with a spyglass worn as a bauble ({@link SneakZoom#spyglass}), the local player counts as
 * looking through a spyglass: the game draws the spyglass overlay, hides the hands, slows the mouse and hides the
 * crosshair, and whatever else asks whether the player is scoping (Kingdoms' Night Bleeders) sees it too.
 */
@Mixin(Player.class)
abstract class WornSpyglassMixin {
	@Inject(method = "isScoping", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$wornSpyglass(CallbackInfoReturnable<Boolean> cir) {
		if (SneakZoom.spyglass() && (Object) this == Minecraft.getInstance().player) {
			cir.setReturnValue(true);
		}
	}
}
