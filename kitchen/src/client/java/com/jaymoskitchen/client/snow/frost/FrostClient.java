package com.jaymoskitchen.client.snow.frost;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.jaymoskitchen.client.snow.frost.EngulfClient;

public final class FrostClient {
    private static final float GROW_SPEED = 7.0f;
    private static final float MELT_SPEED = 2.5f;
    private static final Frost NONE = new Frost(0, 0, false);
    private static final Map<Integer, Frost> BY_ENTITY = new HashMap<Integer, Frost>();
    private static final Map<Integer, Anim> ANIM = new HashMap<Integer, Anim>();
    private static final Map<Integer, Long> SEEN = new HashMap<Integer, Long>();
    private static final int STALE_TICKS = 50;

    private FrostClient() {
    }

    public static void set(int entityId, int stacks, int face, boolean trapped) {
        if (stacks <= 0 && face <= 0 && !trapped) {
            BY_ENTITY.remove(entityId);
            SEEN.remove(entityId);
        } else {
            BY_ENTITY.put(entityId, new Frost(stacks, face, trapped));
            SEEN.put(entityId, FrostClient.worldTime());
        }
    }

    public static Frost get(int entityId) {
        Frost f = FrostClient.live(entityId);
        return f == null ? NONE : f;
    }

    private static Frost live(int entityId) {
        long age;
        Frost f = BY_ENTITY.get(entityId);
        if (f == null) {
            return null;
        }
        Long seen = SEEN.get(entityId);
        long l = age = seen == null ? Long.MAX_VALUE : FrostClient.worldTime() - seen;
        if (age >= 0L && age <= 50L) {
            return f;
        }
        BY_ENTITY.remove(entityId);
        SEEN.remove(entityId);
        return null;
    }

    private static long worldTime() {
        ClientLevel world = Minecraft.getInstance().level;
        return world == null ? 0L : world.getGameTime();
    }

    public static Shown shown(int entityId) {
        Frost real = FrostClient.live(entityId);
        Anim anim = ANIM.get(entityId);
        if (real == null && anim == null) {
            return null;
        }
        if (anim == null) {
            anim = new Anim();
            ANIM.put(entityId, anim);
        }
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (float)(now - anim.lastNs) / 1.0E9f);
        anim.lastNs = now;
        float bodyTarget = real == null ? 0.0f : (real.trapped() ? 6.0f : (float)Math.min(6, real.stacks()));
        float faceTarget = real == null ? 0.0f : (float)real.face();
        anim.body = FrostClient.approach(anim.body, bodyTarget, dt);
        anim.face = FrostClient.approach(anim.face, faceTarget, dt);
        if (real == null && anim.body <= 0.0f && anim.face <= 0.0f) {
            ANIM.remove(entityId);
            return null;
        }
        return new Shown(anim.body, anim.face, real != null && real.trapped());
    }

    private static float approach(float value, float target, float dt) {
        if (value < target) {
            return Math.min(target, value + 7.0f * dt);
        }
        if (value > target) {
            return Math.max(target, value - 2.5f * dt);
        }
        return value;
    }

    public static void forget(int entityId) {
        BY_ENTITY.remove(entityId);
        SEEN.remove(entityId);
        ANIM.remove(entityId);
    }

    public static void clear() {
        BY_ENTITY.clear();
        SEEN.clear();
        ANIM.clear();
        EngulfClient.clear();
    }

    public record Frost(int stacks, int face, boolean trapped) {
    }

    private static final class Anim {
        float body;
        float face;
        long lastNs = System.nanoTime();

        private Anim() {
        }
    }

    public record Shown(float body, float face, boolean trapped) {
    }
}

