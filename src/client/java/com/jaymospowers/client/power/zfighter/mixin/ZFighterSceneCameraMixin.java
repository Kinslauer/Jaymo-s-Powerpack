package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.ZFighterOpeningsClient;
import com.jaymospowers.client.power.zfighter.ZFighterScenesClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Z Fighter's scene shots ({@link ZFighterScenesClient}: a sense's glance, a foe's arrival) turn the view, and only
 * the view: the camera stays where it is. Two exceptions move it: once round a spot (the sky's stone), and a long shot
 * from behind someone looking out (the Chamber-Worn at the Lookout's edge).
 * Just under a beam battle's film, which has the last word.
 */
@Mixin(value = Camera.class, priority = 1900)
abstract class ZFighterSceneCameraMixin {
	@Shadow
	private boolean detached;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$sceneShot(float partialTicks, CallbackInfo ci) {
		double[] film = ZFighterOpeningsClient.camera(this.minecraft, partialTicks);
		if (film != null) {
			// a start's opening: its cuts, then home into your eyes (ZFighterOpeningsClient)
			this.setRotation((float)film[3], (float)film[4]);
			this.setPosition(film[0], film[1], film[2]);
			this.detached = film[5] > 0.5;
			return;
		}
		double[] round = ZFighterScenesClient.orbit(this.minecraft, partialTicks);
		if (round != null) {
			// (once round a spot, or the long shot: the camera leaves you, you're seen in it)
			this.setRotation((float)round[3], (float)round[4]);
			this.setPosition(round[0], round[1], round[2]);
			this.detached = true;
			return;
		}
		float[] view = ZFighterScenesClient.view(this.minecraft, partialTicks);
		if (view != null) {
			this.setRotation(view[0], view[1]);
		}
	}
}
