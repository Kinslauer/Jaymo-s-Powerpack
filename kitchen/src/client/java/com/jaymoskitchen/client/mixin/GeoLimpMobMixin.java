package com.jaymoskitchen.client.mixin;

import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.ragdoll.LimpMobs;
import com.jaymoskitchen.client.ragdoll.PoseGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A GeckoLib mob lying limp (see LimpMobs) is laid on its ragdoll as a whole, in place of GeckoLib's own turn. Built like
 * a person, its limbs follow the physics too, limp or a corpse (RagdollPose#geo).
 */
@Mixin(GeoEntityRenderer.class)
abstract class GeoLimpMobMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$limpState(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		try {
			LimpMobs.extract(entity, state, partialTicks);
			com.jaymoskitchen.client.ragdoll.RisePose.extract(entity, state, partialTicks);
			if (entity instanceof net.minecraft.world.entity.LivingEntity body && state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living) {
				// shoved, and catching its balance
				com.jaymoskitchen.client.ragdoll.BalanceDraw.extract(body, living, partialTicks);
			}
			com.jaymoskitchen.client.footing.GeoFooting.extract((GeoEntityRenderer<?, ?>) (Object) this, entity, state);
			com.jaymoskitchen.client.ragdoll.GeoGround.extract(entity, state);
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.failed(e, state);
		}
	}

	@Inject(method = "adjustRenderPose(Lcom/geckolib/renderer/base/RenderPassInfo;)V", at = @At("TAIL"))
	private void jaymoskitchen$limbs(RenderPassInfo<?> info, CallbackInfo ci) {
		try {
			com.jaymoskitchen.client.footing.GeoFooting.apply(info);
			com.jaymoskitchen.client.ragdoll.RigMeasure.geo((GeoEntityRenderer<?, ?>) (Object) this, info);
			com.jaymoskitchen.client.ragdoll.RagdollPose.geo(info);
			com.jaymoskitchen.client.ragdoll.GeoBalance.legs(info);
			com.jaymoskitchen.client.ragdoll.GeoGround.apply(info);
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.failed(e, info.renderState());
		}
	}

	@Inject(method = "applyRotations", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$limpPlace(RenderPassInfo<?> info, PoseStack poseStack, float nativeScale, CallbackInfo ci) {
		PoseGuard.before(poseStack);
		try {
			if (info.renderState() instanceof EntityRenderState state && LimpMobs.place(state, poseStack, nativeScale)) {
				ci.cancel();
			}
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.turned(e, info.renderState(), poseStack);
		}
	}

	/** Getting back up (GetUp): the whole body laid out and raised as the rise has it, after GeckoLib's own turn. */
	@Inject(method = "applyRotations", at = @At("TAIL"))
	private void jaymoskitchen$rise(RenderPassInfo<?> info, PoseStack poseStack, float nativeScale, CallbackInfo ci) {
		if (info.renderState() instanceof EntityRenderState state) {
			PoseGuard.before(poseStack);
			try {
				com.jaymoskitchen.client.ragdoll.RisePose.Frame rise = state.getData(com.jaymoskitchen.client.ragdoll.RisePose.KEY);
				if (rise != null) {
					poseStack.translate(0.0F, com.jaymoskitchen.client.ragdoll.RisePose.seat(rise), 0.0F);
					com.jaymoskitchen.client.ragdoll.RisePose.rotate(rise, poseStack, rise.bodyRot());
				}
				com.jaymoskitchen.client.ragdoll.GeoBalance.rotate(info, poseStack);
			} catch (RuntimeException | LinkageError e) {
				PoseGuard.turned(e, state, poseStack);
			}
		}
	}
}
