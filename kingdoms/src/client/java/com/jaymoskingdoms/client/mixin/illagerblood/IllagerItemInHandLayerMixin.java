package com.jaymoskingdoms.client.mixin.illagerblood;

import com.jaymoskingdoms.client.IllagerPlayerBody;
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

/**
 * (Andy 2026-12-12: "the sword isnt held in hand as it moves, it floats in mid air") An illager-born player's body is drawn back
 * from the player's height to the illager's own (IllagerPlayerBody): what's held is drawn back the same way, inside the item's
 * own push, so it stays in the illager's hand.
 */
@Mixin(ItemInHandLayer.class)
abstract class IllagerItemInHandLayerMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0,
		shift = At.Shift.AFTER))
	private void jaymoskingdoms$illagerHeldBack(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
		PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		IllagerPlayerBody.drawnBack(state, poseStack);
	}
}
