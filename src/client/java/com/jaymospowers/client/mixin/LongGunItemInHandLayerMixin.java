package com.jaymospowers.client.mixin;

import com.jaymospowers.client.CrawlPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lying down with a long gun, the gun follows the bent arm to where its hand is ({@link CrawlPose#gunInHand}). */
@Mixin(ItemInHandLayer.class)
abstract class LongGunItemInHandLayerMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void jaymospowers$bentArm(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		CrawlPose.gunInHand(state, arm, ((RenderLayer<?, ?>) (Object) this).getParentModel() instanceof HumanoidModel<?> body
			? arm == HumanoidArm.RIGHT ? body.rightArm : body.leftArm : null, pose);
	}
}
