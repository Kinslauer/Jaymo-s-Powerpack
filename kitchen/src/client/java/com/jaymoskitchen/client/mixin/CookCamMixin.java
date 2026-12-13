package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.hands.CookCam;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cooking by hand, the camera leaves your eyes for {@link CookCam}'s close-up of the station. */
@Mixin(Camera.class)
abstract class CookCamMixin {
	@Shadow
	private boolean detached;
	@Shadow
	private float xRot;
	@Shadow
	private float yRot;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	public abstract Vec3 position();

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymoskitchen$cookCam(float partialTicks, CallbackInfo ci) {
		double[] f = CookCam.view(this.minecraft, this.position(), this.yRot, this.xRot, partialTicks);
		if (f != null) {
			this.setPosition(f[0], f[1], f[2]);
			this.setRotation((float) f[3], (float) f[4]);
			this.detached = true;
		}
	}
}
