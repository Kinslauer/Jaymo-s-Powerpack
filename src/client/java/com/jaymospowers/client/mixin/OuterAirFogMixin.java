package com.jaymospowers.client.mixin;

import com.jaymospowers.client.power.zfighter.sky.OuterAirClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The air of the uncharted worlds closing in ({@link OuterAirClient}). */
@Mixin(FogRenderer.class)
abstract class OuterAirFogMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void jaymospowers$outerAir(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount, ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		OuterAirClient.fog(cir.getReturnValue());
	}
}
