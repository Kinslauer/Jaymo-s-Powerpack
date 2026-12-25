package com.jaymostinkering.mixin.client;

import com.jaymostinkering.neo.client.extensions.common.ClientFluidHooks;
import com.jaymostinkering.neo.client.extensions.common.IClientFluidTypeExtensions;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the camera overlay of a fluid whose type registered client extensions, after the game's own screen effects */
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
  @Inject(method = "submit", at = @At("TAIL"))
  private void jaymostinkering$fluidOverlay(float partialTicks, SubmitNodeCollector collector, PlayerRenderState player, CameraRenderState camera, boolean hideGui, CallbackInfo ci) {
    AvatarRenderState avatar = player.avatarRenderState;
    if (!player.hasPlayer || avatar == null || avatar.isSpectator || !camera.isFirstPerson || camera.entityRenderState.isSleeping) {
      return;
    }
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.player == null) {
      return;
    }
    IClientFluidTypeExtensions extension = ClientFluidHooks.extensionAtEyes(minecraft.player);
    if (extension != null) {
      extension.renderOverlay(minecraft, new PoseStack(), collector);
    }
  }
}
