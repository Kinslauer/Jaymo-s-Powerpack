package com.jaymospowers.client.mixin;

import com.jaymospowers.client.DhWeatherFog;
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
 * Keeps each frame's fog for {@link DhWeatherFog} (Distant Horizons' far land fogs over with our weather). Only the
 * object is kept: every other mod's fog mixin changes that same object before the caller gets it, so by the time
 * Distant Horizons draws, it holds the fog the frame really used.
 */
@Mixin(FogRenderer.class)
abstract class FarFogEdgeMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void jaymospowers$keepFog(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount,
		ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		DhWeatherFog.record(cir.getReturnValue(), renderDistanceInChunks);
	}
}
