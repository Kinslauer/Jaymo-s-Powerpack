package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.climate.ShiverView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Shivering twitches the field of view ({@link ShiverView#fov}), as the camera hands it to its projection. */
@Mixin(Camera.class)
abstract class ShiverFovMixin {
	@ModifyArg(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"), index = 2)
	private float jaymoskitchen$shiverFov(float fov) {
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		// (Cold Sweat picks) heatstroke's slow swell, then the shiver's twitch
		return ShiverView.fov(com.jaymoskitchen.client.climate.HeatSway.fov(fov, partial), partial);
	}
}
