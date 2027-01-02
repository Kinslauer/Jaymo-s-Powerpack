package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.StowedHold;
import com.jaymospowers.client.fight.SwingPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The weapon drawn where its clip puts the blade, not at the end of the arm ({@link SwingPose#submitItem}). */
@Mixin(ItemInHandLayer.class)
abstract class SwingItemInHandLayerMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$posedBlade(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack poseStack,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		StowedHold.model(poseStack);
		if (!StowedHold.away(state, arm) && SwingPose.submitItem(state, item, arm, poseStack, collector, light)) {
			ci.cancel();
		}
	}

	/** A shield between its two holds (see {@code ShieldDraw}). */
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymospowers$shieldHold(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack poseStack,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		SwingPose.turnItem(state, item, stack, arm, poseStack);
		// (or what's put over the back for now)
		StowedHold.turn(((ItemInHandLayer<?, ?>) (Object) this).getParentModel(), state, item, stack, arm, poseStack);
	}
}
