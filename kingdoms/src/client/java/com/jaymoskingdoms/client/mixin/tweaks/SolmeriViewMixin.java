package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.SolmeriView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Solmeri flight rolls your view into a bank and shakes it at the boom and the take-off (see {@link SolmeriView}). */
@Mixin(Camera.class)
abstract class SolmeriViewMixin {
	@Shadow
	private Entity entity;
	@Shadow
	@Final
	private Quaternionf rotation;
	@Shadow
	@Final
	private Vector3f up;
	@Shadow
	@Final
	private Vector3f left;
	@Shadow
	private int matrixPropertiesDirty;

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymoskingdoms$solmeriView(float partialTicks, CallbackInfo ci) {
		if (this.entity == null) {
			return;
		}
		SolmeriView.update(this.entity, partialTicks);
		float roll = SolmeriView.roll(), yaw = SolmeriView.shakeYaw(), pitch = SolmeriView.shakePitch();
		if (roll == 0.0F && yaw == 0.0F && pitch == 0.0F) {
			return;
		}
		this.rotation.rotateY((float)Math.toRadians(-yaw));
		this.rotation.rotateX((float)Math.toRadians(pitch));
		this.rotation.rotateZ((float)Math.toRadians(roll));
		new Vector3f(0.0F, 1.0F, 0.0F).rotate(this.rotation, this.up);
		new Vector3f(-1.0F, 0.0F, 0.0F).rotate(this.rotation, this.left);
		this.matrixPropertiesDirty |= 3;
	}
}
