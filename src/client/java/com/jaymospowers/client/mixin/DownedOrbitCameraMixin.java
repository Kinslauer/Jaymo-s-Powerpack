package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.DownedOrbit;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Out cold, the view swung round the body by the mouse ({@link DownedOrbit}): after every other view (the game's, Shoulder
 * Surfing's), so a late priority, but under the execution camera's and an ultimate's film (2000), which come after it.
 * Pulled back from the body the game's own way, so it stops short of a wall.
 */
@Mixin(value = Camera.class, priority = 1900)
abstract class DownedOrbitCameraMixin {
	@Shadow
	private boolean detached;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void move(float forward, float up, float right);

	@Shadow
	protected abstract float getMaxZoom(float distance);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$downedOrbit(float partialTicks, CallbackInfo ci) {
		double[] view = DownedOrbit.view(this.minecraft, partialTicks);
		if (view != null) {
			this.setRotation((float) view[3], (float) view[4]);
			this.setPosition(view[0], view[1], view[2]);
			this.move(-this.getMaxZoom((float) view[5]), 0.0F, 0.0F);
			this.detached = true;
		}
	}
}
