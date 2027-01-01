package com.jaymospowers.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.FallingBlockRenderer;
import net.minecraft.client.renderer.entity.state.FallingBlockRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.BellBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A bell on its way down ({@code core.topple.Topple}) is drawn bell and all: vanilla's falling blocks draw only the bar it hangs from. */
@Mixin(FallingBlockRenderer.class)
abstract class FallingBellMixin {
	@Unique
	private static final BlockDisplayContext JAYMOSPOWERS$CONTEXT = BlockDisplayContext.create();
	@Unique
	private BlockModelResolver jaymospowers$blocks;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void jaymospowers$blocks(EntityRendererProvider.Context context, CallbackInfo ci) {
		jaymospowers$blocks = context.getBlockModelResolver();
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/FallingBlockRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("TAIL"))
	private void jaymospowers$bell(FallingBlockRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		if (state.movingBlockRenderState.blockState.getBlock() instanceof BellBlock) {
			BlockModelRenderState bell = new BlockModelRenderState();
			jaymospowers$blocks.update(bell, state.movingBlockRenderState.blockState, JAYMOSPOWERS$CONTEXT);
			pose.pushPose();
			pose.translate(-0.5F, 0.0F, -0.5F);
			bell.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
			pose.popPose();
		}
	}
}
