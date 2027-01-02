package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.HeadCam;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.5.74) Limp or dead, in first person: the view rides in the ragdoll's head and falls with it (see HeadCam). */
@Mixin(Camera.class)
abstract class RagdollHeadCamMixin {
	@Shadow
	private boolean detached;
	@Shadow
	private Entity entity;
	@Shadow
	private Vec3 position;
	@Shadow
	private float xRot;
	@Shadow
	private float yRot;
	@Shadow
	@Final
	private Quaternionf rotation;
	@Shadow
	@Final
	private Vector3f forwards;
	@Shadow
	@Final
	private Vector3f up;
	@Shadow
	@Final
	private Vector3f left;
	@Shadow
	private int matrixPropertiesDirty;

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymoskitchen$ragdollHeadCam(float partialTicks, CallbackInfo ci) {
		if (this.detached) {
			return;
		}
		Vector3d eye = new Vector3d();
		Quaternionf view = null;
		Vec3 rising = null;
		try {
			view = HeadCam.view(this.entity, partialTicks, eye);
			if (view == null) {
				// getting back up (GetUp): the view rides up with the head, looking wherever the player looks
				rising = com.jaymoskitchen.client.ragdoll.RisePose.eye(this.entity, partialTicks, this.position);
			}
		} catch (RuntimeException | LinkageError e) {
			com.jaymoskitchen.client.ragdoll.PoseGuard.failed(e, null);
		}
		if (view == null) {
			if (rising != null) {
				this.setPosition(rising);
			}
			return;
		}
		this.rotation.set(view);
		this.forwards.set(0.0F, 0.0F, -1.0F).rotate(view);
		this.up.set(0.0F, 1.0F, 0.0F).rotate(view);
		this.left.set(-1.0F, 0.0F, 0.0F).rotate(view);
		// the plain angles of where the face points, for whatever reads those instead of the rotation
		this.xRot = (float) Math.toDegrees(Math.asin(Math.clamp(-this.forwards.y, -1.0F, 1.0F)));
		this.yRot = (float) Math.toDegrees(Math.atan2(-this.forwards.x, this.forwards.z));
		this.matrixPropertiesDirty |= 3;
		this.setPosition(new Vec3(eye.x, eye.y, eye.z));
	}
}
