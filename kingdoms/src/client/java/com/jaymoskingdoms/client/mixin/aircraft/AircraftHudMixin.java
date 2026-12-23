package com.jaymoskingdoms.client.mixin.aircraft;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy's pick (2026-12-23): the electronic gyroscope's HUD (Immersive Aircraft's {@code OverlayRenderer}) is drawn only
 * while the aircraft is flying, not while it stands on the ground or floats on water. Its dials stay as they are.
 */
@Mixin(targets = "immersive_aircraft.client.OverlayRenderer")
abstract class AircraftHudMixin {
	@Inject(method = "renderAircraftHUD", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$onlyFlying(Minecraft client, GuiGraphicsExtractor context, float tickDelta, int barHeightOffset,
		@Coerce Entity aircraft, CallbackInfo ci) {
		if (aircraft.onGround() || aircraft.isInWater()) {
			ci.cancel();
		}
	}
}
