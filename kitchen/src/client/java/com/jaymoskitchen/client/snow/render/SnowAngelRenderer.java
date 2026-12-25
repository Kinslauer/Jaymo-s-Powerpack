package com.jaymoskitchen.client.snow.render;

import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.client.snow.render.SnowAngelTextures;
import com.jaymoskitchen.snow.registry.SnowAngelBlockEntity;

public class SnowAngelRenderer
implements BlockEntityRenderer<SnowAngelBlockEntity, SnowAngelRenderer.State> {
    private static final float TOP = 0.127f;

    public State createRenderState() {
        return new State();
    }

    public void extractRenderState(SnowAngelBlockEntity be, State state, float tickProgress, Vec3 cameraPos, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(be, state, tickProgress, cameraPos, crumbling);
        state.texture = be.angels().isEmpty() ? null : SnowAngelTextures.get(be.getBlockPos(), be.version(), be.angels());
    }

    public void submit(State state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        if (state.texture == null) {
            return;
        }
        int light = state.lightCoords;
        float[][] corners = new float[][]{{0.0f, 0.0f}, {0.0f, 1.0f}, {1.0f, 1.0f}, {1.0f, 0.0f}};
        queue.submitCustomGeometry(matrices, RenderTypes.entityCutout((Identifier)state.texture), (entry, vc) -> {
            for (float[] c : corners) {
                vc.addVertex(entry, c[0], 0.127f, c[1]).setColor(-1).setUv(c[0], c[1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0.0f, 1.0f, 0.0f);
            }
        });
    }

    public static class State
    extends BlockEntityRenderState {
        @Nullable Identifier texture;
    }
}

