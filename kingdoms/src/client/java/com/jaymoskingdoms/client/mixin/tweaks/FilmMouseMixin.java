package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.PlaceIntroClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A place's entrance ({@link PlaceIntroClient#mouseHeld()}): the mouse doesn't turn you while the film flies, so the glide
 * back into your eyes is never shaken (Andy, 2026-12-11). Walking off frees it again.
 */
@Mixin(MouseHandler.class)
abstract class FilmMouseMixin {
	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
	private double jaymoskingdoms$filmYaw(double yaw) {
		return PlaceIntroClient.mouseHeld() ? 0.0 : yaw;
	}

	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
	private double jaymoskingdoms$filmPitch(double pitch) {
		return PlaceIntroClient.mouseHeld() ? 0.0 : pitch;
	}
}
