package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.SpearCouch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.effects.SpearAnimations;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A spear held couched in first person, jabbing ahead on a blow ({@link SpearCouch}). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class SpearCouchFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymospowers$couchSpear(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) ItemStack stack,
		@Local(argsOnly = true) PoseStack pose) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !SpearCouch.spear(stack) || player.isUsingItem() && player.getUsedItemHand() == hand) {
			// (in use, the game's charge, a raised guard or a block holds it)
			return;
		}
		SpearCouch.couch(pose, hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite());
	}

	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void jaymospowers$spearJab(FirstPersonHandsAndItemsRenderer self, float attack, PoseStack pose, int side, HumanoidArm arm,
		Operation<Void> original, @Local(argsOnly = true) ItemStack stack) {
		if (SpearCouch.spear(stack)) {
			SpearAnimations.firstPersonAttack(attack, pose, side, arm);
		} else {
			original.call(self, attack, pose, side, arm);
		}
	}

	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/effects/SpearAnimations;firstPersonUse(FLcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymospowers$chargeCouched(float hitFeedback, PoseStack pose, float ticks, HumanoidArm arm, ItemStack stack, Operation<Void> original) {
		original.call(hitFeedback, pose, SpearCouch.chargeTicks(ticks, stack), arm, stack);
	}
}
