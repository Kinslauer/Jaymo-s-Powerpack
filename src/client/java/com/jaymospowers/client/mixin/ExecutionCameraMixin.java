package com.jaymospowers.client.mixin;

import com.jaymospowers.client.finisher.ExecutionCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The execution camera's shots ({@link ExecutionCamera}) move and turn the camera, after every other view (the game's,
 * over the shoulder, Shoulder Surfing's), so a late priority, as an ultimate's film has.
 */
@Mixin(value = Camera.class, priority = 2000)
abstract class ExecutionCameraMixin {
	@Shadow
	private boolean detached;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$executionShot(float partialTicks, CallbackInfo ci) {
		double[] view = ExecutionCamera.view(this.minecraft, partialTicks);
		if (view != null) {
			this.setRotation((float) view[3], (float) view[4]);
			this.setPosition(view[0], view[1], view[2]);
			this.detached = true;
		}
	}
}
