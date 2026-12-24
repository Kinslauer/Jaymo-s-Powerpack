package com.jaymoskitchen.client.snow.anim;

import net.minecraft.world.entity.player.Player;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.anim.SnowAnimations;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

public final class HoldPose {
    private static final float SX = 5.0f;
    private static final float SY = 2.0f;
    private static final float ARM = 9.5f;
    public static final float RELEASE = 1.5f;
    public static final int CHEST_THROW_TICKS = 8;
    private static final Map<Integer, Vector3f> PLACED = new HashMap<Integer, Vector3f>();

    private HoldPose() {
    }

    public static @Nullable Pose compute(Avatar player, float tickProgress, float limbSwing, float limbAmount) {
        ItemStack main = player.getMainHandItem();
        float age = (float)player.tickCount + tickProgress;
        float chestT = SnowAnimations.chestThrowAge(player, tickProgress);
        if (chestT >= 0.0f) {
            return HoldPose.chestThrow(player, chestT, SnowAnimations.chestThrowSize(player), main, age, limbSwing, limbAmount);
        }
        if (SnowballChunkItem.isCradled(main) && player.getOffhandItem().isEmpty()) {
            float aim = 0.0f;
            if (player.isUsingItem()) {
                aim = Compat.clamp(((float)player.getTicksUsingItem() + tickProgress) / 4.0f, 0.0f, 1.0f);
            }
            return HoldPose.cradle(SnowballChunkItem.getSize(main), aim, age, limbSwing, limbAmount, 1.0f);
        }
        if (SnowballChunkItem.isTwoHanded(main) && !SnowAnimations.isThrowingBig(player) && !SnowAnimations.isClashing(player.getId())) {
            float size = SnowballChunkItem.getSize(main);
            float w = 1.0f;
            float lift = SnowAnimations.liftProgress(player, tickProgress);
            if (lift < 1.0f) {
                w = HoldPose.smooth((lift - 0.6f) / 0.4f);
            }
            if (player.isUsingItem()) {
                w = 1.0f - HoldPose.smooth(((float)player.getTicksUsingItem() + tickProgress) / 4.0f);
            }
            return HoldPose.carry(size, age, limbSwing, limbAmount, w);
        }
        if (player instanceof Player holder) {
            // Cryo's giant ball: its own body over their head, their arms up to it
            BigSnowballEntity up = BigSnowballEntity.heldBy(holder);
            if (up != null) {
                return HoldPose.carry(up.getSize(), age, limbSwing, limbAmount, 1.0f);
            }
        }
        return null;
    }

    private static Pose cradle(float size, float aim, float age, float limbSwing, float limbAmount, float weight) {
        Vector3f c = new Vector3f((Vector3fc)HoldPose.place(size, false));
        float r = size * 8.0f;
        c.add(0.0f, -3.5f * aim, 1.5f * aim);
        c.y += HoldPose.bob(size, age, limbSwing, limbAmount, false);
        return HoldPose.holding(c, r, size, false, weight);
    }

    private static Pose carry(float size, float age, float limbSwing, float limbAmount, float weight) {
        Vector3f c = new Vector3f((Vector3fc)HoldPose.place(size, true));
        float r = size * 8.0f;
        c.y += HoldPose.bob(size, age, limbSwing, limbAmount, true);
        c.x += Mth.sin((double)(age * 0.07f)) * Math.min(1.5f, 0.15f * size);
        return HoldPose.holding(c, r, size, true, weight);
    }

    private static Pose holding(Vector3f c, float r, float size, boolean overhead, float weight) {
        float[] right = HoldPose.armTo(HoldPose.contact(c, r, true, overhead), true);
        float[] left = HoldPose.armTo(HoldPose.contact(c, r, false, overhead), false);
        return new Pose(right, left, weight, c, size, overhead);
    }

    private static Pose chestThrow(Avatar player, float t, float size, ItemStack main, float age, float limbSwing, float limbAmount) {
        boolean next;
        float r = size * 8.0f;
        Vector3f start = new Vector3f((Vector3fc)HoldPose.place(size, false)).add(0.0f, -3.5f, 1.5f);
        float[] fwdR = HoldPose.armTo(new Vector3f(-2.5f, 3.0f, -9.5f), true);
        float[] fwdL = HoldPose.armTo(new Vector3f(2.5f, 3.0f, -9.5f), false);
        if (t < 1.5f) {
            float k = 1.0f - (1.0f - t / 1.5f) * (1.0f - t / 1.5f);
            Vector3f c = new Vector3f((Vector3fc)start).add(0.0f, 1.0f * k, -9.0f * k);
            float[] right = HoldPose.armTo(HoldPose.contact(c, r, true, false), true);
            float[] left = HoldPose.armTo(HoldPose.contact(c, r, false, false), false);
            return new Pose(right, left, 1.0f, c, size, false);
        }
        float back = HoldPose.smooth((t - 3.0f) / 5.0f);
        boolean bl = next = SnowballChunkItem.isCradled(main) && player.getOffhandItem().isEmpty();
        if (next) {
            Pose hold = HoldPose.cradle(SnowballChunkItem.getSize(main), 0.0f, age, limbSwing, limbAmount, 1.0f);
            return new Pose(HoldPose.lerp(back, fwdR, hold.right()), HoldPose.lerp(back, fwdL, hold.left()), 1.0f, back > 0.5f ? hold.ball() : null, hold.size(), false);
        }
        return new Pose(fwdR, fwdL, 1.0f - back, null, size, false);
    }

    private static float bob(float size, float age, float limbSwing, float limbAmount, boolean overhead) {
        float breathe = Mth.sin((double)(age * 0.11f)) * 0.25f;
        float step = Math.abs(Mth.sin((double)(limbSwing * 0.6662f))) * Math.min(1.0f, limbAmount) * (overhead ? 0.6f + size * 0.35f : 0.4f + size * 0.5f);
        return breathe + Math.min(3.0f, step);
    }

    private static Vector3f contact(Vector3f c, float r, boolean right, boolean overhead) {
        float side = right ? -1.0f : 1.0f;
        Vector3f n = overhead ? new Vector3f(side * 0.6f, 1.0f, 0.15f) : new Vector3f(side, 0.3f, 0.55f);
        return n.normalize().mul(r).add((Vector3fc)c);
    }

    private static float[] armTo(Vector3f target, boolean right) {
        float cp;
        float dz;
        float dy;
        float sx = right ? -5.0f : 5.0f;
        float dx = (target.x - sx) * (float)(right ? 1 : -1);
        float len = (float)Math.sqrt(dx * dx + (dy = target.y - 2.0f) * dy + (dz = target.z) * dz);
        if (len < 1.0E-4f) {
            return new float[]{0.0f, 0.0f, 0.0f};
        }
        dx /= len;
        dy /= len;
        float p = (float)Math.asin(Compat.clamp(dz /= len, -1.0f, 1.0f));
        if (dy < 0.0f) {
            p = (float)(-Math.PI) - p;
        }
        float roll = Math.abs(cp = Mth.cos((double)p)) < 1.0E-4f ? 0.0f : (float)Math.atan2(-dx / cp, dy / cp);
        return new float[]{p, 0.0f, right ? roll : -roll};
    }

    private static Vector3f place(float size, boolean overhead) {
        int key = Math.round(size * 100.0f) * 2 + (overhead ? 1 : 0);
        return PLACED.computeIfAbsent(key, k -> HoldPose.solvePlace(size, overhead));
    }

    private static Vector3f solvePlace(float size, boolean overhead) {
        float r = size * 8.0f;
        Vector3f base = overhead ? new Vector3f(0.0f, -8.0f - r, -3.0f) : new Vector3f(0.0f, 6.0f, -2.0f - r);
        Vector3f axis = overhead ? new Vector3f(0.0f, -0.6f, -0.8f) : new Vector3f(0.0f, 0.25f, -1.0f).normalize();
        Vector3f best = null;
        float bestScore = Float.MAX_VALUE;
        for (float t = -24.0f; t <= 48.0f; t += 0.25f) {
            Vector3f hand;
            float reach;
            float score;
            Vector3f c = new Vector3f((Vector3fc)axis).mul(t).add((Vector3fc)base);
            if (HoldPose.boxDistance(c, -4.0f, -8.0f, -4.0f, 4.0f, 0.0f, 4.0f) < r * 0.95f || HoldPose.boxDistance(c, -4.0f, 0.0f, -2.0f, 4.0f, 12.0f, 2.0f) < r * 0.95f || !((score = Math.abs((reach = (hand = HoldPose.contact(c, r, true, overhead)).distance(-5.0f, 2.0f, 0.0f)) - 9.215f) + Math.abs(t) * 0.01f) < bestScore)) continue;
            bestScore = score;
            best = c;
        }
        return best != null ? best : base;
    }

    private static float boxDistance(Vector3f p, float x0, float y0, float z0, float x1, float y1, float z1) {
        float dx = Math.max(Math.max(x0 - p.x, 0.0f), p.x - x1);
        float dy = Math.max(Math.max(y0 - p.y, 0.0f), p.y - y1);
        float dz = Math.max(Math.max(z0 - p.z, 0.0f), p.z - z1);
        return (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float smooth(float x) {
        x = Compat.clamp(x, 0.0f, 1.0f);
        return x * x * (3.0f - 2.0f * x);
    }

    private static float[] lerp(float k, float[] a, float[] b) {
        return new float[]{Mth.lerp((float)k, (float)a[0], (float)b[0]), Mth.lerp((float)k, (float)a[1], (float)b[1]), Mth.lerp((float)k, (float)a[2], (float)b[2])};
    }

    public static void apply(ModelPart arm, float[] angles, float weight, boolean right) {
        if (weight <= 0.0f) {
            return;
        }
        arm.x = Mth.lerp((float)weight, (float)arm.x, (float)(right ? -5.0f : 5.0f));
        arm.y = Mth.lerp((float)weight, (float)arm.y, (float)2.0f);
        arm.z = Mth.lerp((float)weight, (float)arm.z, (float)0.0f);
        arm.xRot = Mth.lerp((float)weight, (float)arm.xRot, (float)angles[0]);
        arm.yRot = Mth.lerp((float)weight, (float)arm.yRot, (float)angles[1]);
        arm.zRot = Mth.lerp((float)weight, (float)arm.zRot, (float)angles[2]);
    }

    public record Pose(float[] right, float[] left, float weight, @Nullable Vector3f ball, float size, boolean overhead) {
    }
}

