package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionfc;
import com.jaymoskitchen.client.snow.render.SnowballCubeRenderState;
import com.jaymoskitchen.client.snow.render.SnowballStyle;

public class SnowballCubeRenderer
extends ThrownItemRenderer<Snowball> {
    private static final float CUBE_SIZE = 0.3f;
    private static final float SPIN_SPEED = 18.0f;
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();

    public SnowballCubeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public SnowballCubeRenderState createRenderState() {
        return new SnowballCubeRenderState();
    }

    @Override
    public void extractRenderState(Snowball entity, ThrownItemRenderState thrown, float tickProgress) {
        super.extractRenderState(entity, thrown, tickProgress);
        SnowballCubeRenderState state = (SnowballCubeRenderState)thrown;
        state.snow = entity.getItem().is(Items.SNOWBALL);
        this.shadowRadius = state.snow ? 0.15f : 0.0f;
        state.spinOffset = entity.getId() * 47 % 360;
        Entity camera = Minecraft.getInstance().getCameraEntity();
        state.hidden = entity.tickCount < 2 && camera != null && camera.distanceToSqr((Entity)entity) < 12.25;
    }

    @Override
    public void submit(ThrownItemRenderState thrown, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState cameraState) {
        SnowballCubeRenderState state = (SnowballCubeRenderState)thrown;
        if (!state.snow) {
            super.submit(state, matrices, queue, cameraState);
            return;
        }
        if (!state.hidden) {
            float spin = state.ageInTicks * 18.0f + state.spinOffset;
            matrices.pushPose();
            matrices.translate(0.0f, 0.125f, 0.0f);
            matrices.rotate((Quaternionfc)Axis.YP.rotationDegrees(spin));
            matrices.rotate((Quaternionfc)Axis.XP.rotationDegrees(spin * 0.7f));
            SnowballStyle.renderCentered(matrices, queue, state.lightCoords, state.outlineColor, 0.3f);
            matrices.popPose();
        }
    }
}

