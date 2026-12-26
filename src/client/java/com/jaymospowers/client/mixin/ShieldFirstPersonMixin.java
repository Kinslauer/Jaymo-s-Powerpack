package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.GuardClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla and tower shields keep vanilla's first-person blocking pose out of the center view even though the new combat
 * core ({@link GuardClient}) drives the raise without vanilla's {@code isUsingItem}.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class ShieldFirstPersonMixin {
	@Unique
	private boolean jaymospowers$fakedBlock;
	@Unique
	private @Nullable InteractionHand jaymospowers$savedHand;
	@Unique
	private int jaymospowers$savedRemaining;

	@Inject(method = "submitHandsWithItems", at = @At("HEAD"))
	private void jaymospowers$beginVanillaShield(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector,
		PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		this.jaymospowers$fakedBlock = false;
		AvatarRenderState avatar = playerState.avatarRenderState;
		InteractionHand hand = GuardClient.shieldHand();
		if (avatar == null || avatar.isUsingItem || hand == null || !GuardClient.vanillaShieldUp()) {
			return;
		}
		this.jaymospowers$fakedBlock = true;
		this.jaymospowers$savedHand = avatar.useItemHand;
		this.jaymospowers$savedRemaining = state.useItemRemainingTicks;
		avatar.isUsingItem = true;
		avatar.useItemHand = hand;
		state.useItemRemainingTicks = 72000;
	}

	@Inject(method = "submitHandsWithItems", at = @At("RETURN"))
	private void jaymospowers$endVanillaShield(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector,
		PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		if (!this.jaymospowers$fakedBlock) {
			return;
		}
		this.jaymospowers$fakedBlock = false;
		AvatarRenderState avatar = playerState.avatarRenderState;
		if (avatar != null) {
			avatar.isUsingItem = false;
			avatar.useItemHand = this.jaymospowers$savedHand;
		}
		state.useItemRemainingTicks = this.jaymospowers$savedRemaining;
	}
}
