package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Random;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.client.snow.render.SnowmanDecorRender;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanModel;

public class BigSnowballRenderer
extends EntityRenderer<BigSnowballEntity, BigSnowballRenderer.State> {
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final float STRETCH_PER_SPEED = 0.1f;
    private static final float MAX_STRETCH = 0.22f;
    private static final float[][] PILE = new float[][]{{-1.0f, 0.0f, -1.0f}, {0.0f, 0.0f, -1.0f}, {1.0f, 0.0f, -1.0f}, {-1.0f, 0.0f, 0.0f}, {0.0f, 0.0f, 0.0f}, {1.0f, 0.0f, 0.0f}, {-1.0f, 0.0f, 1.0f}, {0.0f, 0.0f, 1.0f}, {1.0f, 0.0f, 1.0f}, {-0.5f, 1.0f, -0.5f}, {0.5f, 1.0f, -0.5f}, {-0.5f, 1.0f, 0.5f}, {0.5f, 1.0f, 0.5f}, {-0.5f, 2.0f, 0.0f}, {0.5f, 2.0f, 0.0f}, {0.0f, 3.0f, 0.0f}};

    public BigSnowballRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public State createRenderState() {
        return new State();
    }

    public void extractRenderState(BigSnowballEntity entity, State state, float tickProgress) {
        Vec3 v;
        double speed;
        super.extractRenderState(entity, state, tickProgress);
        state.size = entity.renderSize < 0.0f ? entity.getSize() : Mth.lerp((float)tickProgress, (float)entity.lastRenderSize, (float)entity.renderSize);
        entity.lastRollRot.slerp((Quaternionfc)entity.rollRot, tickProgress, state.roll);
        state.forming = entity.getState() == 1;
        state.freezing = entity.isFreezing();
        state.ammo = entity.getAmmo();
        state.clashing = entity.isClashing();
        state.packed = entity.isPacked();
        state.id = entity.getId();
        state.decor = entity.decorView();
        state.stretch = 0.0f;
        if (entity.getState() == 3 && (speed = (v = entity.getDeltaMovement()).length()) > 0.05) {
            state.stretch = Math.min(0.22f, (float)speed * 0.1f);
            state.stretchRot.rotationTo(0.0f, 0.0f, 1.0f, (float)(v.x / speed), (float)(v.y / speed), (float)(v.z / speed));
        }
        float s = state.size;
        state.hidden = entity.tickCount < 4 && state.distanceToCameraSq < ((double)s + 1.5) * ((double)s + 1.5);
    }

    protected float getShadowRadius(State state) {
        return state.size * 0.5f;
    }

    private void renderPile(State state, PoseStack matrices, SubmitNodeCollector queue) {
        float cube = 0.22f;
        int n = Math.min(state.ammo, PILE.length);
        for (int i = 0; i < n; ++i) {
            float[] p = PILE[i];
            matrices.pushPose();
            matrices.translate(p[0] * cube * 1.05f, cube / 2.0f + p[1] * cube * 0.92f, p[2] * cube * 1.05f);
            matrices.rotate((Quaternionfc)Axis.YP.rotationDegrees((float)(i * 37 % 90)));
            SnowballStyle.renderCentered(matrices, queue, state.lightCoords, state.outlineColor, cube, state.packed, state.id + i);
            matrices.popPose();
        }
    }

    public void submit(State state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState cameraState) {
        if (state.hidden) {
            return;
        }
        if (state.ammo > 1) {
            this.renderPile(state, matrices, queue);
            super.submit(state, matrices, queue, cameraState);
            return;
        }
        float s = state.size;
        matrices.pushPose();
        matrices.translate(0.0f, s / 2.0f, 0.0f);
        if (state.clashing) {
            float shake = 0.05f * Math.max(1.0f, s * 0.5f);
            long seed = (long)Math.floor(state.ageInTicks) * 341873128712L + (long)state.id * 132897987541L;
            Random r = new Random(seed);
            matrices.translate((r.nextFloat() - 0.5f) * 2.0f * shake, (r.nextFloat() - 0.5f) * 1.2f * shake, (r.nextFloat() - 0.5f) * 2.0f * shake);
            SnowballStyle.renderCentered(matrices, queue, state.lightCoords, state.outlineColor, s, state.packed, state.id);
            matrices.popPose();
            super.submit(state, matrices, queue, cameraState);
            return;
        }
        if (state.freezing) {
            float shake = 0.03f * Math.max(1.0f, s);
            matrices.translate(Mth.sin((double)(state.ageInTicks * 2.7f)) * shake, 0.0f, Mth.cos((double)(state.ageInTicks * 3.1f)) * shake);
        }
        if (state.forming) {
            matrices.rotate((Quaternionfc)Axis.YP.rotationDegrees(state.ageInTicks * 14.0f));
            matrices.rotate((Quaternionfc)Axis.XP.rotationDegrees(Mth.sin((double)(state.ageInTicks * 0.9f)) * 12.0f));
        }
        if (state.stretch > 0.0f) {
            float k = state.stretch;
            matrices.rotate((Quaternionfc)state.stretchRot);
            matrices.scale(1.0f - k * 0.5f, 1.0f - k * 0.5f, 1.0f + k);
            matrices.rotate((Quaternionfc)new Quaternionf((Quaternionfc)state.stretchRot).conjugate());
        }
        matrices.rotate((Quaternionfc)state.roll);
        SnowballStyle.renderCentered(matrices, queue, state.lightCoords, state.outlineColor, s, state.packed, state.id);
        for (SnowmanModel.Decor d : state.decor) {
            SnowmanDecorRender.render(matrices, queue, state.lightCoords, d, s);
        }
        matrices.popPose();
        super.submit(state, matrices, queue, cameraState);
    }

    public static class State
    extends EntityRenderState {
        public float size;
        public final Quaternionf roll = new Quaternionf();
        public boolean forming;
        public boolean freezing;
        public boolean hidden;
        public int ammo;
        public boolean clashing;
        public boolean packed;
        public int id;
        public List<SnowmanModel.Decor> decor = List.of();
        public float stretch;
        public final Quaternionf stretchRot = new Quaternionf();
    }
}

