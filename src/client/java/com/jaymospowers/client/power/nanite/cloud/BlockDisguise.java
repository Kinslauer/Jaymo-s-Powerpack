package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A finished block disguise, drawn as the real block (the way a minecart draws the block it carries): the
 * same model, textures and shading as the blocks around it, so there's nothing to give it away.
 */
public final class BlockDisguise {
	private BlockDisguise() {
	}

	private static final BlockDisplayContext CONTEXT = BlockDisplayContext.create();
	private static @Nullable BlockModelResolver resolver;

	public static void submit(final PlayerFrame frame, final BlockState block, final SubmitNodeCollector collector, final int light, final int outlineColor) {
		if (resolver == null) {
			resolver = new BlockModelResolver(Minecraft.getInstance().getModelManager());
		}
		final BlockModelRenderState model = new BlockModelRenderState();
		resolver.update(model, block, CONTEXT);
		if (model.isEmpty()) {
			return;
		}
		final PoseStack poseStack = new PoseStack();
		poseStack.last().set(frame.rootPose);
		// the block's model fills 0..1; the disguise stands centred on your feet
		poseStack.translate(-0.5F, 0.0F, -0.5F);
		model.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, outlineColor);
	}
}
