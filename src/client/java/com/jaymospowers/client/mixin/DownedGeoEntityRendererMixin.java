package com.jaymospowers.client.mixin;

import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymospowers.client.finisher.ScenePose;
import com.jaymospowers.client.wounds.DownedPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Someone downed that GeckoLib draws (a Graveyard ghoul, our own GeckoLib mobs) is laid on the ground too: its renderer
 * isn't a LivingEntityRenderer, so {@code DownedLivingEntityRendererMixin} never saw it and it stood there downed.
 */
@Mixin(value = GeoEntityRenderer.class, remap = false)
abstract class DownedGeoEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$downedState(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		if (entity instanceof LivingEntity living && state instanceof LivingEntityRenderState livingState) {
			DownedPose.extract(living, livingState, partialTicks);
			ScenePose.extract(living, livingState, partialTicks);
			// (Fiery beasts) GeckoLib beasts get the whole-body moments too
		}
	}

	/** How the pose stack stood before the body was turned (drawn one at a time, on the render thread). */
	@Unique
	private PoseStack.@Nullable Pose jaymospowers$before;

	@Inject(method = "applyRotations", at = @At("HEAD"))
	private void jaymospowers$sceneBefore(RenderPassInfo<?> info, PoseStack poseStack, float nativeScale, CallbackInfo ci) {
		this.jaymospowers$before = (Object) info.renderState() instanceof LivingEntityRenderState state && ScenePose.on(state) ? poseStack.last().copy() : null;
	}

	@Inject(method = "applyRotations", at = @At("RETURN"))
	private void jaymospowers$downedLying(RenderPassInfo<?> info, PoseStack poseStack, float nativeScale, CallbackInfo ci) {
		if ((Object) info.renderState() instanceof LivingEntityRenderState state && state.deathTime <= 0.0F) {
			DownedPose.rotate(state, poseStack, nativeScale);
			if (this.jaymospowers$before != null) {
				ScenePose.rotate(state, poseStack, this.jaymospowers$before, nativeScale);
			}
		}
	}

	@Inject(method = "adjustRenderPose(Lcom/geckolib/renderer/base/RenderPassInfo;)V", at = @At("TAIL"))
	private void jaymospowers$downedBones(RenderPassInfo<?> info, CallbackInfo ci) {
		DownedPose.geo(info);
		ScenePose.geo(info);
	}
}
