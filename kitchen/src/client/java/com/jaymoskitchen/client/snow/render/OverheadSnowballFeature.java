package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.render.SnowRenderData;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

public class OverheadSnowballFeature
extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();

    public OverheadSnowballFeature(RenderLayerParent<AvatarRenderState, PlayerModel> context) {
        super(context);
    }

    public void submit(PoseStack matrices, SubmitNodeCollector queue, int light, AvatarRenderState state, float limbAngle, float limbDistance) {
        Float size = SnowRenderData.OVERHEAD_SIZE.get((EntityRenderState)state);
        if (size == null) {
            return;
        }
        float s = size.floatValue();
        float charge = state.isUsingItem ? Compat.clamp(state.ticksUsingItem / (float)SnowballChunkItem.fullChargeTicks(s), 0.0f, 1.0f) : 0.0f;
        float e = 1.0f - (1.0f - charge) * (1.0f - charge);
        matrices.pushPose();
        matrices.scale(-1.0f, -1.0f, 1.0f);
        matrices.translate(0.0f, 0.65f + s / 2.0f + 0.15f * e, 0.35f * e);
        SnowballStyle.renderCentered(matrices, queue, light, state.outlineColor, s);
        matrices.popPose();
    }
}

