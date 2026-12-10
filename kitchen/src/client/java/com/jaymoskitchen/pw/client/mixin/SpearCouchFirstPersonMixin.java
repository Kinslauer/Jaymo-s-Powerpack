package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.SpearCouch;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A spear held couched in first person, jabbing out along the shaft on a blow and braced through a charge
 * ({@link SpearCouch}). The hand's sideways swing, the game's upright stab and the game's charge raise are left out for
 * spears: the couch does all three.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class SpearCouchFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymoskitchen$couchSpear(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) ItemStack stack,
		@Local(argsOnly = true) PoseStack pose, @Local(argsOnly = true, ordinal = 2) float attack) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !SpearCouch.spear(stack)) {
			return;
		}
		float reach;
		if (player.isUsingItem() && player.getUsedItemHand() == hand) {
			if (stack.getUseAnimation() != ItemUseAnimation.SPEAR) {
				// a raised guard, a block, a throw: that holds it
				return;
			}
			reach = SpearCouch.charge(player.getTicksUsingItem());
		} else {
			LivingEntity.SwingDescription swing = player.getCurrentSwing();
			reach = swing != null && swing.hand() == hand ? SpearCouch.jab(attack) : 0.0F;
		}
		SpearCouch.couch(pose, hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite(), reach);
	}

	@WrapOperation(method = "submitArmWithItem", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArmWithItem(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void jaymoskitchen$noSpearSwing(FirstPersonHandsAndItemsRenderer self, float attack, PoseStack pose, int side, HumanoidArm arm,
		Operation<Void> original, @Local(argsOnly = true) ItemStack stack) {
		if (!SpearCouch.spear(stack)) {
			original.call(self, attack, pose, side, arm);
		}
	}

	/** (26.4: the swing and the spear's stab moved into applyItemSwingAnimation, which has the hand, not the stack) */
	@WrapOperation(method = "applyItemSwingAnimation", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArmWithItem(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
	private void jaymoskitchen$noSpearSwingIn(FirstPersonHandsAndItemsRenderer self, float attack, PoseStack pose, int side, HumanoidArm arm,
		Operation<Void> original, @Local(argsOnly = true) InteractionHand hand) {
		if (!jaymoskitchen$spearIn(hand)) {
			original.call(self, attack, pose, side, arm);
		}
	}

	@WrapOperation(method = "applyItemSwingAnimation", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/effects/SpearAnimations;firstPersonAttack(FLcom/mojang/blaze3d/vertex/PoseStack;I)V"))
	private void jaymoskitchen$noSpearStab(float attack, PoseStack pose, int side, Operation<Void> original, @Local(argsOnly = true) InteractionHand hand) {
		if (!jaymoskitchen$spearIn(hand)) {
			original.call(attack, pose, side);
		}
	}

	private static boolean jaymoskitchen$spearIn(InteractionHand hand) {
		var player = net.minecraft.client.Minecraft.getInstance().player;
		return player != null && SpearCouch.spear(player.getItemInHand(hand));
	}

	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/model/effects/SpearAnimations;firstPersonUse(FLcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymoskitchen$noChargeRaise(float hitFeedback, PoseStack pose, float ticks, HumanoidArm arm, ItemStack stack, Operation<Void> original) {
		if (!SpearCouch.spear(stack)) {
			original.call(hitFeedback, pose, ticks, arm, stack);
		}
	}
}
