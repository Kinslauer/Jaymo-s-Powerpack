package com.jaymospowers.test.nanite.mixin;

import com.jaymospowers.test.nanite.FixedCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: lets a test film from a fixed spot while the player keeps moving under its own controls. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void nanotechTest$pinCamera(final float partialTicks, final CallbackInfo ci) {
		if (FixedCamera.active) {
			this.setRotation(FixedCamera.yaw, FixedCamera.pitch);
			this.setPosition(FixedCamera.x, FixedCamera.y, FixedCamera.z);
		}
	}
}
