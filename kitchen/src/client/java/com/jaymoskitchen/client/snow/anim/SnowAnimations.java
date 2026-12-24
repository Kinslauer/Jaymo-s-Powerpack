package com.jaymoskitchen.client.snow.anim;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

/** What each body is doing with snow (carrying, throwing, scooping, clashing), and the clips that go with it. */
public final class SnowAnimations {
    private static final Identifier SMALL_THROW = Snow.id("snow_throw"), QUICK_LEFT = Snow.id("quick_throw_left"), QUICK_RIGHT = Snow.id("quick_throw_right");
    static final Map<Avatar, Long> LIFT_AT = new WeakHashMap<>(), PUT_DOWN_AT = new WeakHashMap<>(), THROW_UNTIL = new WeakHashMap<>();
    static final Map<Avatar, Boolean> WAS_CHARGING = new WeakHashMap<>();
    static final Map<Avatar, Integer> CHARGED_TICKS = new WeakHashMap<>();
    static final Map<Avatar, Float> CHARGED_SIZE = new WeakHashMap<>();
    private static final Map<Avatar, Long> SMALL_THROW_UNTIL = new WeakHashMap<>(), CHEST_AT = new WeakHashMap<>();
    private static final Map<Avatar, Float> AIM_SIZE = new WeakHashMap<>(), CHEST_SIZE = new WeakHashMap<>();
    private static final Map<Avatar, Boolean> PULLING = new WeakHashMap<>();
    private static final Map<Avatar, long[]> HAND_BALL_UNTIL = new WeakHashMap<>();
    private static final Map<Integer, Long> CLASHING = new HashMap<>(), SCOOPING = new HashMap<>();
    private static final long[] OWN_PLAYED = {Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE};

    /** Without Player Animation Library the balls still fly and the arms still hold them; only the clips are missing. */
    public static void init() {
        if (PalFirstPerson.PAL) {
            PalSnow.init();
        }
    }

    public static void playCarry(Avatar player, boolean lift) {
        (lift ? LIFT_AT : PUT_DOWN_AT).put(player, SnowAnimations.worldTime());
        (lift ? PUT_DOWN_AT : LIFT_AT).remove(player);
    }

    public static float liftProgress(Avatar player, float tickProgress) {
        Long at = LIFT_AT.get(player);
        if (at == null) {
            return 1.0f;
        }
        float t = ((float)(SnowAnimations.worldTime() - at) + tickProgress) / 8.0f;
        return t < 0.0f || t >= 1.0f ? 1.0f : t;
    }

    static boolean recent(Map<Avatar, Long> map, Avatar player, int ticks) {
        Long at = map.get(player);
        if (at == null) {
            return false;
        }
        long age = SnowAnimations.worldTime() - at;
        return age >= 0L && age < (long)ticks;
    }

    public static Float throwingHandBall(Avatar player) {
        ItemStack main = player.getMainHandItem();
        if (player.isUsingItem() && main.is(ModItems.SNOWBALL_CHUNK) && !SnowballChunkItem.isTwoHanded(main)) {
            float size = SnowballChunkItem.getSize(main);
            AIM_SIZE.put(player, Float.valueOf(size));
            return SnowAnimations.isCradleSize(player, size) ? null : Float.valueOf(size);
        }
        if (SnowAnimations.chestThrowAge(player, 0.0f) >= 0.0f) {
            return null;
        }
        Long until = SMALL_THROW_UNTIL.get(player);
        if (until != null && SnowAnimations.ahead(until, 5) && until - SnowAnimations.worldTime() > 4L) {
            return AIM_SIZE.getOrDefault(player, Float.valueOf(0.35f));
        }
        return null;
    }

    public static boolean isThrowingSmall(Avatar player) {
        Long until = SMALL_THROW_UNTIL.get(player);
        return until != null && SnowAnimations.ahead(until, 5);
    }

    private static boolean isCradleSize(Avatar player, float size) {
        return size >= 0.5f && size < 1.0f && player.getOffhandItem().isEmpty();
    }

    public static float chestThrowAge(Avatar player, float tickProgress) {
        Long at = CHEST_AT.get(player);
        if (at == null) {
            return -1.0f;
        }
        float t = (float)(SnowAnimations.worldTime() - at) + tickProgress;
        if (t < 0.0f || t >= 8.0f) {
            return -1.0f;
        }
        return t;
    }

    public static float chestThrowSize(Avatar player) {
        return CHEST_SIZE.getOrDefault(player, Float.valueOf(0.75f)).floatValue();
    }

    public static boolean holdsInBothArms(Avatar player) {
        return SnowAnimations.chestThrowAge(player, 0.0f) >= 0.0f || SnowballChunkItem.isCradled(player.getMainHandItem()) && player.getOffhandItem().isEmpty();
    }

    public static boolean isClashing(int entityId) {
        Long at = CLASHING.get(entityId);
        if (at == null) {
            return false;
        }
        long dt = SnowAnimations.worldTime() - at;
        if (dt >= 0L && dt <= 30L) {
            return true;
        }
        CLASHING.remove(entityId);
        return false;
    }

    public static void setClashing(int entityId, boolean on) {
        if (on) {
            CLASHING.put(entityId, SnowAnimations.worldTime());
        } else {
            CLASHING.remove(entityId);
        }
    }

    public static void clearClashing() {
        CLASHING.clear();
        SCOOPING.clear();
    }

    public static void setScooping(int entityId, boolean on) {
        if (on) {
            SCOOPING.put(entityId, SnowAnimations.worldTime());
        } else {
            SCOOPING.remove(entityId);
        }
    }

    static boolean isScooping(int entityId) {
        Long since = SCOOPING.get(entityId);
        if (since == null) {
            return false;
        }
        long age = SnowAnimations.worldTime() - since;
        if (age >= 0L && age <= 30L) {
            return true;
        }
        SCOOPING.remove(entityId);
        return false;
    }

    static long worldTime() {
        ClientLevel world = Minecraft.getInstance().level;
        return world == null ? 0L : world.getGameTime();
    }

    static boolean ahead(long until, int maxAhead) {
        long left = until - SnowAnimations.worldTime();
        return left > 0L && left <= (long)maxAhead;
    }

    private SnowAnimations() {
    }

    public static boolean isPlaying(Avatar player) {
        return PalFirstPerson.PAL && PalSnow.isActive(player, PalSnow.LAYER);
    }

    public static boolean isThrowLayerPlaying(Avatar player) {
        return PalFirstPerson.PAL && PalSnow.isActive(player, PalSnow.THROW_LAYER);
    }

    public static void playQuickThrow(Avatar player, boolean left) {
        int windup = 3;
        SnowAnimations.HAND_BALL_UNTIL.computeIfAbsent(player, p -> new long[2])[left ? 0 : 1] = SnowAnimations.worldTime() + (long)windup;
        if (PalFirstPerson.PAL) {
            PalSnow.trigger(player, left ? PalSnow.LEFT_LAYER : PalSnow.RIGHT_LAYER, left ? QUICK_LEFT : QUICK_RIGHT);
        }
    }

    public static void playSmallThrow(Avatar player) {
        SMALL_THROW_UNTIL.put(player, SnowAnimations.worldTime() + 5L);
        float size = AIM_SIZE.getOrDefault(player, Float.valueOf(SnowballChunkItem.getSize(player.getMainHandItem()))).floatValue();
        if (size >= 0.5f && size < 1.0f && player.getOffhandItem().isEmpty()) {
            CHEST_AT.put(player, SnowAnimations.worldTime());
            CHEST_SIZE.put(player, Float.valueOf(size));
            return;
        }
        if (PalFirstPerson.PAL) {
            PalSnow.trigger(player, PalSnow.THROW_LAYER, SMALL_THROW);
        }
    }

    public static void markOwnThrow(int slot) {
        SnowAnimations.OWN_PLAYED[slot] = SnowAnimations.worldTime();
    }

    public static boolean consumeOwnEcho(int slot) {
        long dt = SnowAnimations.worldTime() - OWN_PLAYED[slot];
        if (dt < 0L || dt > 10L) {
            return false;
        }
        SnowAnimations.OWN_PLAYED[slot] = Long.MIN_VALUE;
        return true;
    }

    public static int handBalls(Avatar player) {
        long[] until = HAND_BALL_UNTIL.get(player);
        if (until == null) {
            return 0;
        }
        int windup = 3;
        return (SnowAnimations.ahead(until[0], windup) ? 1 : 0) | (SnowAnimations.ahead(until[1], windup) ? 2 : 0);
    }

    public static boolean isThrowingBig(Avatar player) {
        Long until = THROW_UNTIL.get(player);
        return until != null && SnowAnimations.ahead(until, 11) && !player.isUsingItem();
    }

    static boolean pulling(Player p, BigSnowballEntity ball) {
        double rz;
        double rx = ball.getX() - p.getX();
        double len = Math.sqrt(rx * rx + (rz = ball.getZ() - p.getZ()) * rz);
        if (len < 1.0E-4) {
            return false;
        }
        double away = ((ball.getX() - ball.xo) * rx + (ball.getZ() - ball.zo) * rz) / len;
        boolean was = Boolean.TRUE.equals(PULLING.get(p));
        boolean now = was ? away < 0.005 : away < -0.015;
        PULLING.put((Avatar)p, now);
        return now;
    }
}
