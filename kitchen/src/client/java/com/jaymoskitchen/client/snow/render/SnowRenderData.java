package com.jaymoskitchen.client.snow.render;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Quaternionf;
import com.jaymoskitchen.client.snow.anim.HoldPose;
import com.jaymoskitchen.client.snow.frost.ColdLook;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.client.snow.render.SnowDataHolder;

public final class SnowRenderData {
    public static final Key<Float> OVERHEAD_SIZE = new Key("snow:overhead_size");
    public static final Key<Float> OVERHEAD_LIFT = new Key("snow:overhead_lift");
    public static final Key<Float> THROW_BALL = new Key("snow:throw_ball");
    public static final Key<HoldPose.Pose> HOLD_POSE = new Key("snow:hold_pose");
    public static final Key<Boolean> OVERHEAD_PACKED = new Key("snow:overhead_packed");
    public static final Key<FrostClient.Shown> FROST = new Key("snow:frost");
    public static final Key<FrostClient.Shown> MOB_FROST = new Key("snow:mob_frost");
    public static final Key<Quaternionf> ENGULF_TILT = new Key("snow:engulf_tilt");
    public static final Key<float[]> ANGEL = new Key("snow:angel");
    public static final Key<Integer> HAND_BALLS = new Key("snow:hand_balls");
    public static final Key<ColdLook> COLD = new Key("snow:cold");
    public static final Key<ColdLook> MOB_COLD = new Key("snow:mob_cold");

    private SnowRenderData() {
    }

    public record Key<T>(String name) {
        public T get(EntityRenderState state) {
            return (T)((SnowDataHolder)state).snow$data().get(this);
        }

        public void set(EntityRenderState state, T value) {
            ((SnowDataHolder)state).snow$data().put(this, value);
        }
    }
}

