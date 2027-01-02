package com.jaymospowers.client.power.darktide.mixin;

import com.jaymospowers.client.power.darktide.DarktidePose;
import com.jaymospowers.power.darktide.DarktideBlade;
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

/** The blade of dark water runs up out of your own fist as you draw it ({@link DarktidePose#growBlade}). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class DarktideBladeFirstPersonMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymospowers$bladeForms(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand, @Local(argsOnly = true) PoseStack pose) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && hand == InteractionHand.MAIN_HAND && DarktideBlade.is(player.getMainHandItem())) {
			DarktidePose.growBlade(DarktidePose.now(player), pose);
		}
	}
}
