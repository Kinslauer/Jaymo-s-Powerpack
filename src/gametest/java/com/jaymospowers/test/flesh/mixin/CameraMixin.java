package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.FleshCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: films from a fixed spot (as nanite's FixedCamera does; this rig runs without the other tests). */
@Mixin(value = Camera.class, priority = 9000)
abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void flesh$pin(final float partialTicks, final CallbackInfo ci) {
		if (FleshCamera.on) {
			this.setRotation(FleshCamera.yaw, FleshCamera.pitch);
			this.setPosition(FleshCamera.x, FleshCamera.y, FleshCamera.z);
		}
	}
}
