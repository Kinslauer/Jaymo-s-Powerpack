package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.client.snow.render.SnowmanDecorRender;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.entity.SnowmanModel;

public class SnowmanRenderer
extends EntityRenderer<SnowmanEntity, SnowmanRenderer.State> {
    public SnowmanRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public State createRenderState() {
        return new State();
    }

    public void extractRenderState(SnowmanEntity e, State s, float tickProgress) {
        super.extractRenderState(e, s, tickProgress);
        s.model = e.getModel();
        s.yaw = Mth.rotLerp((float)tickProgress, (float)e.yBodyRotO, (float)e.yBodyRot);
        s.walk = e.walkAnimation.position(tickProgress);
        s.walkAmount = Math.min(1.0f, e.walkAnimation.speed(tickProgress));
        s.pumpkin = e.hasPumpkin();
        s.melt = e.deathTime > 0 ? com.jaymoskitchen.corpse.SnowMelt.progress(e.deathTime + tickProgress) : 0.0f;
        s.hurt = s.melt > 0.0f ? 0 : e.hurtTime;
        s.sway = e.swayDegrees(tickProgress);
        s.bob = e.swayBob(tickProgress);
        s.chargeSize = e.getChargeSize();
        s.chargePos = s.chargeSize > 0.0f ? e.chargeBallLocal(s.chargeSize) : null;
    }

    protected float getShadowRadius(State s) {
        return s.boundingBoxWidth * 0.5f;
    }

    public void submit(State s, PoseStack m, SubmitNodeCollector q, CameraRenderState camera) {
        SnowmanModel model = s.model;
        float h = model.height();
        m.pushPose();
        m.rotate((Quaternionfc)Axis.YP.rotationDegrees(-s.yaw));
        if (s.melt > 0.0f) {
            com.jaymoskitchen.client.corpse.SnowMeltPose.squash(s.melt, m);
        }
        m.translate(0.0f, s.bob, 0.0f);
        m.rotate((Quaternionfc)Axis.ZP.rotationDegrees(s.sway));
        if (s.hurt > 0) {
            float j = Mth.sin((double)(s.ageInTicks * 3.1f)) * 0.04f * Math.min(3.0f, h) * (float)s.hurt / 10.0f;
            m.translate(j, 0.0f, -j);
        }
        int stick = 0;
        for (int i = 0; i < model.parts.size(); ++i) {
            SnowmanModel.Part p = model.parts.get(i);
            m.pushPose();
            m.translate(p.x(), p.y() + p.size() / 2.0f, p.z());
            SnowballStyle.renderCentered(m, q, s.lightCoords, s.outlineColor, p.size(), p.packed(), p.seed());
            for (SnowmanModel.Decor d : model.decor) {
                if (d.part() != i) continue;
                if (s.chargePos != null && SnowmanModel.kindOf(d.item()) == SnowmanModel.Kind.STICK) {
                    float r = s.chargeSize * 0.5f;
                    float a = s.ageInTicks * 0.35f + (float)(stick++ % 2) * (float)Math.PI;
                    Vector3f hand = new Vector3f((Vector3fc)s.chargePos).add(Mth.cos((double)a) * r, Mth.sin((double)a) * r, -r * 0.4f);
                    Vector3f from = new Vector3f(p.x() + d.x(), p.y() + p.size() / 2.0f + d.y(), p.z() + d.z());
                    SnowmanDecorRender.renderStickTo(m, q, s.lightCoords, d, p.size(), hand.sub((Vector3fc)from));
                    continue;
                }
                SnowmanDecorRender.render(m, q, s.lightCoords, d, p.size());
            }
            m.popPose();
        }
        if (s.chargeSize > 0.0f && s.chargePos != null) {
            m.pushPose();
            m.translate(s.chargePos.x, s.chargePos.y, s.chargePos.z);
            SnowballStyle.renderCentered(m, q, s.lightCoords, s.outlineColor, s.chargeSize, true, 7);
            m.popPose();
        }
        if (s.pumpkin && model.head != null) {
            SnowmanModel.Head head = model.head;
            BlockState block = (BlockState)(head.block().contains("jack_o_lantern") ? Blocks.JACK_O_LANTERN : Blocks.CARVED_PUMPKIN).defaultBlockState().setValue((Property)CarvedPumpkinBlock.FACING, (Comparable)Direction.SOUTH);
            float hs = head.size();
            SnowmanDecorRender.box(m, q, block, block.is(Blocks.JACK_O_LANTERN) ? 0xF000F0 : s.lightCoords, head.x() - hs / 2.0f, head.y(), head.z() - hs / 2.0f, head.x() + hs / 2.0f, head.y() + hs, head.z() + hs / 2.0f);
        }
        m.popPose();
        super.submit(s, m, q, camera);
    }

    public static class State
    extends EntityRenderState {
        public SnowmanModel model = new SnowmanModel();
        public float yaw;
        public float walk;
        public float walkAmount;
        public boolean pumpkin;
        public int hurt;
        public float melt;
        public float sway;
        public float bob;
        public float chargeSize;
        public Vector3f chargePos;
    }
}

