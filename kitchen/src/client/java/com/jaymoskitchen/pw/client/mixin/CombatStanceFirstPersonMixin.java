package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.FirstPersonCombatStance;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person combat stances, low-profile FOV clarity framing, bare-fists corner guard, and throw follow-through
 * ({@link FirstPersonCombatStance}). Off with the wheel's stance switch ({@code ViewToggles#stance}), all but a held blow's wind-up. Priority 1100 lets {@code PowerArmsFirstPersonMixin} claim power poses first.
 */
@Mixin(value = FirstPersonHandsAndItemsRenderer.class, priority = 1100)
abstract class CombatStanceFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymoskitchen$combatHeldStance(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand,
		@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose,
		@Local(argsOnly = true, ordinal = 0) float partialTicks) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			FirstPersonCombatStance.poseHeld(player, hand, stack, pose, partialTicks);
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$combatBareArms(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks,
		float xRot, InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack,
		SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
		AvatarRenderState avatar = playerState.avatarRenderState;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !itemStack.isEmpty() || state.isScoping || avatar == null || avatar.isInvisible) {
			return;
		}
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? avatar.mainArm : avatar.mainArm.getOpposite();
		poseStack.pushPose();
		if (!FirstPersonCombatStance.poseEmptyArm(player, hand, arm, poseStack, partialTicks)) {
			poseStack.popPose();
			return;
		}
		((CarryArmInvoker)this).jaymoskitchen$renderPlayerArm(poseStack, collector, lightCoords, inverseArmHeight,
<<<<<<< HEAD
			hand == InteractionHand.MAIN_HAND ? attack : 0.0F, hand, arm, playerState);
=======
			hand == InteractionHand.MAIN_HAND && !FirstPersonCombatStance.ownsSwing(player, hand) ? attack : 0.0F, arm, playerState);
>>>>>>> b5ac51c48b12d2416b3e736d957c1adaeeefc1c7
		poseStack.popPose();
		ci.cancel();
	}
}
