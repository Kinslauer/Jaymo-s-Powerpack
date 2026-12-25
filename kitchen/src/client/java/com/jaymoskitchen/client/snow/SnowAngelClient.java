package com.jaymoskitchen.client.snow;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientPlatform;
import com.jaymoskitchen.client.snow.render.SnowAngelTextures;
import com.jaymoskitchen.snow.network.SnowNetworking;

public final class SnowAngelClient {
    public static final int FALL_TICKS = 8;
    public static final int UP_TICKS = 10;
    private static final float SWING_SPEED = 0.34f;
    private static final Map<Integer, Pose> POSES = new HashMap<Integer, Pose>();
    private static int clock;
    private static final float MAX_SNOW = 0.24f;

    private SnowAngelClient() {
    }

    public static void register() {
        ClientPlatform.receive(SnowNetworking.AngelS2C.ID, payload -> {
            if (payload.on()) {
                Pose p = new Pose();
                p.yaw = payload.yaw();
                p.start = clock;
                POSES.put(payload.entityId(), p);
            } else {
                Pose p = POSES.get(payload.entityId());
                if (p != null && p.lying) {
                    p.lying = false;
                    p.up = false;
                    p.upStart = clock;
                    p.snowTarget = 0.0f;
                    SnowAngelClient.shakeOffSnow(Minecraft.getInstance(), payload.entityId(), p);
                }
            }
        });
        ClientPlatform.receive(SnowNetworking.AngelFlapS2C.ID, payload -> {
            Pose p = POSES.get(payload.entityId());
            if (p == null) {
                return;
            }
            p.up = payload.up();
            p.arms = payload.arms();
            p.legs = payload.legs();
            p.snowTarget = Math.min(0.24f, p.snowTarget + 0.03f);
        });
        ClientPlatform.onDisconnect(() -> {
            POSES.clear();
            Minecraft.getInstance().execute(SnowAngelTextures::clear);
        });
        ClientPlatform.onEndTick(client -> {
            ++clock;
            if (client.level == null || POSES.isEmpty()) {
                return;
            }
            Iterator<Map.Entry<Integer, Pose>> it = POSES.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Pose> e = it.next();
                Pose p = e.getValue();
                if (!p.lying && clock - p.upStart > 10) {
                    it.remove();
                    continue;
                }
                if (p.lying && clock - p.start == 8) {
                    p.snowTarget = Math.max(p.snowTarget, 0.06f);
                }
                p.lastSnow = p.snow;
                p.snow = p.snow < p.snowTarget ? Math.min(p.snowTarget, p.snow + 0.01f) : Math.max(p.snowTarget, p.snow - 0.07f);
                p.lastPhase = p.phase;
                float target = p.up && p.lying ? 1.0f : 0.0f;
                float f = p.phase = p.phase < target ? Math.min(target, p.phase + 0.34f) : Math.max(target, p.phase - 0.34f);
                Entity entity = client.level.getEntity(e.getKey().intValue());
                if (!(entity instanceof Player)) continue;
                Player pl = (Player)entity;
                pl.setYBodyRot(p.yaw);
                pl.yBodyRotO = p.yaw;
            }
        });
    }

    public static @Nullable Pose pose(int entityId) {
        return POSES.get(entityId);
    }

    public static boolean isLying(int entityId) {
        Pose p = POSES.get(entityId);
        return p != null && p.lying;
    }

    public static boolean isGettingUp(int entityId) {
        Pose p = POSES.get(entityId);
        return p != null && !p.lying;
    }

    public static boolean selfBusy() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && POSES.containsKey(mc.player.getId());
    }

    public static boolean selfLying() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && SnowAngelClient.isLying(mc.player.getId());
    }

    public static float lie(Pose p, float tickProgress) {
        float t = p.lying ? ((float)(clock - p.start) + tickProgress) / 8.0f : 1.0f - ((float)(clock - p.upStart) + tickProgress) / 10.0f;
        t = Compat.clamp(t, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    public static float[] limbs(Pose p, float tickProgress) {
        float s = Mth.lerp((float)tickProgress, (float)p.lastPhase, (float)p.phase);
        s = s * s * (3.0f - 2.0f * s);
        return new float[]{p.arms * s, p.legs * s};
    }

    public static float[] head(Player player, Pose p, float tickProgress) {
        Vec3 v = player.getViewVector(tickProgress);
        double f = Math.toRadians(p.yaw);
        double fx = -Math.sin(f);
        double fz = Math.cos(f);
        double rx = -Math.cos(f);
        double rz = -Math.sin(f);
        double up = v.y;
        double towardHead = -(v.x * fx + v.z * fz);
        double right = v.x * rx + v.z * rz;
        float pitch = (float)(-Math.toDegrees(Math.asin(Compat.clamp(towardHead, -1.0, 1.0))));
        float yaw = (float)Math.toDegrees(Math.atan2(right, Math.max(up, 0.05)));
        return new float[]{Compat.clamp(pitch, -45.0f, 60.0f), Compat.clamp(yaw, -75.0f, 75.0f)};
    }

    public static Vec3 eye(Player player, Pose p, float tickProgress, Vec3 standingEye) {
        double f = Math.toRadians(p.yaw);
        Vec3 feetDir = new Vec3(-Math.sin(f), 0.0, Math.cos(f));
        Vec3 right = new Vec3(-Math.cos(f), 0.0, -Math.sin(f));
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        double x = Mth.lerp((double)tickProgress, (double)player.xo, (double)player.getX());
        double y = Mth.lerp((double)tickProgress, (double)player.yo, (double)player.getY());
        double z = Mth.lerp((double)tickProgress, (double)player.zo, (double)player.getZ());
        Vec3 neck = new Vec3(x, y + 0.125, z).subtract(feetDir.scale(0.75));
        float[] h = SnowAngelClient.head(player, p, tickProgress);
        double nod = Math.toRadians(h[0]);
        double turn = Math.toRadians(h[1]);
        Vec3 face = up.scale(Math.cos(nod)).add(feetDir.scale(Math.sin(nod)));
        Vec3 crown = feetDir.scale(-Math.cos(nod)).add(up.scale(Math.sin(nod)));
        face = face.scale(Math.cos(turn)).add(right.scale(Math.sin(turn)));
        Vec3 lyingEye = neck.add(crown.scale(0.25)).add(face.scale(0.22));
        return standingEye.lerp(lyingEye, (double)SnowAngelClient.lie(p, tickProgress));
    }

    public static boolean isFirstPersonSelf(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    public static float snow(Pose p, float tickProgress) {
        return Mth.lerp((float)tickProgress, (float)p.lastSnow, (float)p.snow);
    }

    private static void shakeOffSnow(Minecraft client, int entityId, Pose p) {
        int i;
        Entity entity;
        if (client.level == null || !((entity = client.level.getEntity(entityId)) instanceof Player)) {
            return;
        }
        Player pl = (Player)entity;
        double f = Math.toRadians(p.yaw);
        double fx = -Math.sin(f);
        double fz = Math.cos(f);
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        RandomSource r = client.level.getRandom();
        int count = 4 + (int)(p.snow * 30.0f);
        for (i = 0; i < count; ++i) {
            double along = -0.2 - r.nextDouble() * 1.4;
            double side = (r.nextDouble() - 0.5) * 0.6;
            double x = pl.getX() + fx * along - fz * side;
            double z = pl.getZ() + fz * along + fx * side;
            double y = pl.getY() + 0.15 + r.nextDouble() * 0.35;
            client.level.addParticle((ParticleOptions)snow, x, y, z, (r.nextDouble() - 0.5) * 0.15, 0.1 + r.nextDouble() * 0.15, (r.nextDouble() - 0.5) * 0.15);
        }
        for (i = 0; i < 6; ++i) {
            client.level.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, pl.getX() + (r.nextDouble() - 0.5) * 0.8, pl.getY() + 0.3 + r.nextDouble() * 0.8, pl.getZ() + (r.nextDouble() - 0.5) * 0.8, 0.0, -0.02, 0.0);
        }
    }

    public static final class Pose {
        float yaw;
        boolean lying = true;
        int start;
        int upStart;
        boolean up;
        float arms;
        float legs;
        float phase;
        float lastPhase;
        float snow;
        float lastSnow;
        float snowTarget;
    }
}

