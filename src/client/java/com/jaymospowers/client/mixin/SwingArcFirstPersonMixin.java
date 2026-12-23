package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.SwingArcClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Your blow drawn across the first-person view ({@link SwingArcClient}): while it's under way, each held item is drawn where
 * the blow has it (the swinging weapon along its arc, the other hand's shield or blade dropped out of the way) in place of
 * the game's own hold, swing and the combat stances' framing.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class SwingArcFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$swingArc(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks,
		float xRot, InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack,
		SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || itemStack.isEmpty() || state.isScoping || playerState.avatarRenderState == null || !SwingArcClient.active(player)) {
			return;
		}
		poseStack.pushPose();
		if (SwingArcClient.pose(player, hand, poseStack)) {
			(hand == InteractionHand.MAIN_HAND ? state.mainHandRenderState : state.offHandRenderState)
				.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
			ci.cancel();
			return;
		}
		poseStack.popPose();
	}
}
