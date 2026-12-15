package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wet.WashPose;
import com.jaymospowers.core.wet.ArmourWashing;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In first person, a piece of armour being washed is dipped into the water and lifted out (see WashPose). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class WashFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymospowers$washDip(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) PoseStack pose,
		@Local(argsOnly = true, ordinal = 0) float partialTicks) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && ArmourWashing.washing(player) && player.getUsedItemHand() == hand) {
			WashPose.firstPerson(player, pose, partialTicks);
		}
	}
}
