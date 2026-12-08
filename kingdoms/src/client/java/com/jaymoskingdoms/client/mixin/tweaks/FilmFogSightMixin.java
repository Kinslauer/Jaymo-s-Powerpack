package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.PlaceIntroClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * How far the fog lets the camera see this frame, for a place's film ({@link PlaceIntroClient#sight}): read once every
 * other fog (rain, mist, a storm, smoke, our own and other mods') has had its say, so a late priority.
 */
@Mixin(value = FogRenderer.class, priority = 3000)
abstract class FilmFogSightMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void jaymoskingdoms$filmSight(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount,
		ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		FogData fog = cir.getReturnValue();
		PlaceIntroClient.sight(Math.min(fog.environmentalEnd, fog.renderDistanceEnd));
	}
}
