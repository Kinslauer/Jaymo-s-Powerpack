package com.jaymospowers.client.mixin;

import com.jaymospowers.client.CarryPose;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carried, in first person: the view goes where your head is in the hold (over a shoulder, across the arms...); carried off
 * out cold, it looks where the hanging head does ({@code CarriedEyes}).
 */
@Mixin(Camera.class)
abstract class CarryCameraMixin {
	@Shadow
	private boolean detached;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$carriedView(float partialTicks, CallbackInfo ci) {
		if (this.detached) {
			return;
		}
		// (carried off out cold, coming to: the head hangs looking back past the carrier, turned a little by the mouse)
		float[] look = com.jaymospowers.client.wounds.CarriedEyes.view(this.minecraft, partialTicks);
		if (look != null) {
			this.setRotation(look[0], look[1]);
		}
		Vec3 eyes = CarryPose.carriedEyes(this.minecraft, partialTicks);
		if (eyes != null) {
			this.setPosition(eyes);
		}
	}
}
