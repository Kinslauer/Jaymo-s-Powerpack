package com.jaymoskitchen.pw.client.mixin.camera;

import com.jaymoskitchen.pw.client.camera.ShoulderCamera;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Camera;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Over the shoulder ({@link ShoulderCamera}): where the game pulls the third-person view straight back from the eyes by
 * its own distance, the view goes back, up and to the side instead (cut short at blocks), and the game's own pull is made
 * nothing.
 */
@Mixin(Camera.class)
abstract class ShoulderCameraMixin {
	@Shadow
	protected abstract void move(float forward, float up, float right);

	@WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
	private float jaymoskitchen$overTheShoulder(Camera camera, float distance, Operation<Float> original,
		@Local(argsOnly = true) float partialTicks) {
		if (!ShoulderCamera.active()) {
			return original.call(camera, distance);
		}
		Vector3f to = ShoulderCamera.place(camera, distance, partialTicks);
		move(to.x, to.y, to.z);
		return 0.0F;
	}
}
