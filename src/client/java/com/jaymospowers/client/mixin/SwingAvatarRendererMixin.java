package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.ChargedPunchPose;
import com.jaymospowers.client.fight.HandsPose;
import com.jaymospowers.client.fight.EvadePose;
import com.jaymospowers.client.fight.SwingPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fighter's clip pose, and a dodge's over it, read onto the render state; a roll turned once the body faces its way. */
@Mixin(AvatarRenderer.class)
abstract class SwingAvatarRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$swingPose(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		SwingPose.extract(entity, state, partialTicks);
		HandsPose.extract(entity, state, partialTicks);
		ChargedPunchPose.extract(entity, state, partialTicks);
		EvadePose.extract(entity, state, partialTicks);
		com.jaymospowers.client.power.arsenal.ArsenalWardClient.extract(entity, state, partialTicks);
	}

	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
	private void jaymospowers$dodgeRoll(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		SwingPose.sink(state, poseStack);
		EvadePose.rotate(state, poseStack, bodyRot, entityScale);
	}
}
