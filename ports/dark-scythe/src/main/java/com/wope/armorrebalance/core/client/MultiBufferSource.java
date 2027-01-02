package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;

/** Where the drawing code puts its corners. The game's own interface of this name is gone; {@link Buffers} stands in. */
@FunctionalInterface
public interface MultiBufferSource {
   VertexConsumer getBuffer(RenderType type);
}
