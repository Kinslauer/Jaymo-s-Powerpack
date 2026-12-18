package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A brace of pistols seen from outside, each in its own hand ({@link TaczOneHand#brace}). With a gun in the main hand
 * TaCZ skips drawing whatever the left arm holds (it shows an off-hand gun stowed on the body instead, which
 * {@link TaczOffhandPistolMixin} stops for a brace), so the left hand's pistol is drawn here, as the layer would have
 * drawn it: at the hand, turned the same way, without the use and swing moves (a pistol has none).
 */
@Mixin(ItemInHandLayer.class)
abstract class TaczTwinPistolHandMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;FF)V",
		at = @At("TAIL"), require = 0)
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void jaymospowers$bracePistol(PoseStack pose, SubmitNodeCollector collector, int light, ArmedEntityRenderState state, float yRot, float xRot,
		CallbackInfo ci) {
		if (state.leftHandItemState.isEmpty() || !TaczOneHand.brace(state.rightHandItemStack, state.leftHandItemStack)) {
			return;
		}
		Object model = ((RenderLayer<?, ?>)(Object)this).getParentModel();
		if (!(model instanceof ArmedModel armed)) {
			return;
		}
		pose.pushPose();
		armed.translateToHand(state, HumanoidArm.LEFT, pose);
		pose.rotateDegrees(Axis.XP, -90.0F);
		pose.rotateDegrees(Axis.YP, 180.0F);
		pose.translate(-1.0F / 16.0F, 2.0F / 16.0F, -10.0F / 16.0F);
		state.leftHandItemState.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		pose.popPose();
	}
}
