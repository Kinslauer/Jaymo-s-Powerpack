package com.jaymospowers.client.power.nanite.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A hand out at the end of a stretched arm (the grapple arm, or the other hand grabbing a drop) takes whatever it's
 * holding along with it, instead of leaving it floating where the hand normally is.
 */
@Mixin(PlayerModel.class)
public abstract class HandStretchMixin {
	@Inject(
		method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
		at = @At("TAIL")
	)
	private void nanotech$handOut(final AvatarRenderState state, final HumanoidArm side, final PoseStack poseStack, final CallbackInfo ci) {
		final float out = com.jaymospowers.client.power.nanite.look.GrabLook.handOut((PlayerModel) (Object) this, state, side);
		if (out > 0.0F) {
			poseStack.translate(0.0F, out / 16.0F, 0.0F);
		}
	}
}
