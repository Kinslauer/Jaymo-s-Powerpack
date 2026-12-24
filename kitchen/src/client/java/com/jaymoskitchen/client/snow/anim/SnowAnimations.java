package com.jaymoskitchen.client.snow.anim;

import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.RawAnimation;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.enums.PlayState;
import java.lang.invoke.LambdaMetafactory;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

public final class SnowAnimations {
    public static final Identifier LAYER = Snow.id("snowball_layer");
    public static final Identifier LEFT_LAYER = Snow.id("barrage_left");
    public static final Identifier RIGHT_LAYER = Snow.id("barrage_right");
    private static final Identifier CARRY = Snow.id("carry_overhead");
    private static final Identifier CHARGE = Snow.id("charge_overhead");
    private static final Identifier THROW = Snow.id("throw_overhead");
    private static final Identifier ROLL = Snow.id("snow_roll");
    private static final Identifier SMALL_THROW = Snow.id("snow_throw");
    private static final Identifier HOLD_FRONT = Snow.id("hold_front");
    private static final Identifier AIM = Snow.id("snow_charge");
    private static final Identifier LIFT = Snow.id("lift_overhead");
    private static final Identifier PUT_DOWN = Snow.id("put_down");
    private static Animation aimAnim;
    private static Animation liftAnim;
    private static Animation putDownAnim;
    private static RawAnimation aimRaw;
    private static RawAnimation liftRaw;
    private static RawAnimation putDownRaw;
    public static final int LIFT_TICKS = 8;
    private static final int PUT_DOWN_TICKS = 14;
    private static final Map<Avatar, Long> LIFT_AT;
    private static final Map<Avatar, Long> PUT_DOWN_AT;
    private static Animation holdAnim;
    private static RawAnimation holdRaw;
    private static final Map<Avatar, Long> SMALL_THROW_UNTIL;
    private static final int SMALL_THROW_TICKS = 5;
    private static final int THROW_RELEASE_TICKS = 1;
    private static final Map<Avatar, Float> AIM_SIZE;
    private static final Map<Avatar, Long> CHEST_AT;
    private static final Map<Avatar, Float> CHEST_SIZE;
    public static final Identifier THROW_LAYER;
    private static final Identifier QUICK_LEFT;
    private static final Identifier QUICK_RIGHT;
    private static final Identifier CLASH;
    private static final Identifier SCOOP;
    private static final Map<Integer, Long> CLASHING;
    private static final int CLASH_STALE_TICKS = 30;
    private static Animation clashAnim;
    private static RawAnimation clashRaw;
    private static final Map<Integer, Long> SCOOPING;
    private static final int SCOOP_TIMEOUT_TICKS = 30;
    private static Animation scoopAnim;
    private static RawAnimation scoopRaw;
    private static final int THROW_ANIM_TICKS = 11;
    private static final int PRIORITY = 3000;
    private static Animation carryAnim;
    private static Animation chargeAnim;
    private static Animation throwAnim;
    private static Animation rollAnim;
    private static RawAnimation carryRaw;
    private static RawAnimation chargeRaw;
    private static RawAnimation throwRaw;
    private static RawAnimation rollRaw;
    private static final Map<Avatar, Boolean> WAS_CHARGING;
    private static final Map<Avatar, Long> THROW_UNTIL;
    private static final Map<Avatar, Boolean> PULLING;
    private static final FirstPersonConfiguration SHOW_ARMS;
    private static final FirstPersonConfiguration SHOW_ARMS_ITEM;
    public static final Identifier ANGEL_LAYER;
    private static final Identifier ANGEL_FALL;
    private static final Identifier ANGEL_LIE;
    private static final Identifier ANGEL_UP;
    private static Animation angelLie;
    private static RawAnimation angelDownRaw;
    private static RawAnimation angelUpRaw;
    private static final long[] OWN_PLAYED;
    private static final Map<Avatar, long[]> HAND_BALL_UNTIL;
    private static final Map<Avatar, Integer> CHARGED_TICKS;
    private static final Map<Avatar, Float> CHARGED_SIZE;
    private static final Identifier BOWL;
    private static Animation bowlAnim;
    private static RawAnimation bowlRaw;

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

    private static boolean recent(Map<Avatar, Long> map, Avatar player, int ticks) {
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

    private static boolean isScooping(int entityId) {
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

    private static boolean ahead(long until, int maxAhead) {
        long left = until - SnowAnimations.worldTime();
        return left > 0L && left <= (long)maxAhead;
    }

    private SnowAnimations() {
    }

    public static void init() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 3000, avatar -> {
            PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> SnowAnimations.pick(avatar, ctrl, setter));
            controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            controller.setFirstPersonConfiguration(SHOW_ARMS_ITEM);
            return controller;
        });
        for (Identifier id : new Identifier[]{LEFT_LAYER, RIGHT_LAYER}) {
            PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(id, 3001, avatar -> {
                PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> PlayState.STOP);
                controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
                controller.setFirstPersonConfiguration(SHOW_ARMS);
                return controller;
            });
        }
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(THROW_LAYER, 3001, avatar -> {
            PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> PlayState.STOP);
            controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            controller.setFirstPersonConfiguration(SHOW_ARMS_ITEM);
            return controller;
        });
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(ANGEL_LAYER, 3002, avatar -> {
            PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> {
                SnowAngelClient.Pose pose = SnowAngelClient.pose(avatar.getId());
                if (pose == null) {
                    return PlayState.STOP;
                }
                Animation fall = PlayerAnimResources.getAnimation((Identifier)ANGEL_FALL);
                Animation lie = PlayerAnimResources.getAnimation((Identifier)ANGEL_LIE);
                Animation up = PlayerAnimResources.getAnimation((Identifier)ANGEL_UP);
                if (fall == null || lie == null || up == null) {
                    return PlayState.STOP;
                }
                if (lie != angelLie) {
                    angelLie = lie;
                    angelDownRaw = RawAnimation.begin().thenPlay(fall).thenLoop(lie);
                    angelUpRaw = RawAnimation.begin().thenPlay(up);
                }
                if (!ctrl.isActive()) {
                    ctrl.forceAnimationReset();
                }
                return setter.setAnimation(SnowAngelClient.isLying(avatar.getId()) ? angelDownRaw : angelUpRaw);
            });
            controller.setFirstPersonMode(FirstPersonMode.NONE);
            return controller;
        });
    }

    public static boolean isPlaying(Avatar player) {
        IAnimation layer = PlayerAnimationAccess.getPlayerAnimationLayer((Avatar)player, (Identifier)LAYER);
        return layer != null && layer.isActive();
    }

    public static boolean isThrowLayerPlaying(Avatar player) {
        IAnimation layer = PlayerAnimationAccess.getPlayerAnimationLayer((Avatar)player, (Identifier)THROW_LAYER);
        return layer != null && layer.isActive();
    }

    public static void playQuickThrow(Avatar player, boolean left) {
        int windup = 3;
        SnowAnimations.HAND_BALL_UNTIL.computeIfAbsent(player, p -> new long[2])[left ? 0 : 1] = SnowAnimations.worldTime() + (long)windup;
        IAnimation iAnimation = PlayerAnimationAccess.getPlayerAnimationLayer((Avatar)player, (Identifier)(left ? LEFT_LAYER : RIGHT_LAYER));
        if (iAnimation instanceof PlayerAnimationController) {
            PlayerAnimationController controller = (PlayerAnimationController)iAnimation;
            controller.triggerAnimation(left ? QUICK_LEFT : QUICK_RIGHT);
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
        IAnimation iAnimation = PlayerAnimationAccess.getPlayerAnimationLayer((Avatar)player, (Identifier)THROW_LAYER);
        if (iAnimation instanceof PlayerAnimationController) {
            PlayerAnimationController controller = (PlayerAnimationController)iAnimation;
            controller.triggerAnimation(SMALL_THROW);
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

    private static PlayState pick(Avatar avatar, AnimationController ctrl, AnimationController.AnimationSetter setter) {
        Player p;
        BigSnowballEntity bigSnowballEntity;
        boolean charging;
        if (!SnowAnimations.loadAnimations()) {
            return PlayState.STOP;
        }
        ItemStack main = avatar.getMainHandItem();
        boolean big = SnowballChunkItem.isTwoHanded(main);
        boolean bl = charging = big && avatar.isUsingItem();
        if (Boolean.TRUE.equals(WAS_CHARGING.get(avatar)) && !charging && CHARGED_TICKS.getOrDefault(avatar, 0) >= 5) {
            THROW_UNTIL.put(avatar, SnowAnimations.worldTime() + 11L);
        }
        if (charging) {
            CHARGED_TICKS.put(avatar, avatar.getTicksUsingItem());
            CHARGED_SIZE.put(avatar, Float.valueOf(SnowballChunkItem.getSize(main)));
        }
        WAS_CHARGING.put(avatar, charging);
        if (SnowAnimations.isThrowingBig(avatar) && !SnowAnimations.isClashing(avatar.getId())) {
            if (!ctrl.isActive()) {
                ctrl.forceAnimationReset();
            }
            boolean bowl = bowlRaw != null && CHARGED_SIZE.getOrDefault(avatar, Float.valueOf(0.0f)).floatValue() >= 5.0f;
            return setter.setAnimation(bowl ? bowlRaw : throwRaw);
        }
        boolean aiming = !big && avatar.isUsingItem() && main.is(ModItems.SNOWBALL_CHUNK);
        RawAnimation want = null;
        if (SnowAnimations.isClashing(avatar.getId()) && clashRaw != null) {
            want = clashRaw;
        } else if (charging) {
            want = chargeRaw;
        } else if (big) {
            want = liftRaw != null && SnowAnimations.recent(LIFT_AT, avatar, 10) ? liftRaw : carryRaw;
        } else if (holdRaw != null && SnowAnimations.holdsInBothArms(avatar)) {
            want = holdRaw;
        } else if (aiming && aimRaw != null) {
            want = aimRaw;
        } else if (putDownRaw != null && SnowAnimations.recent(PUT_DOWN_AT, avatar, 14)) {
            want = putDownRaw;
        } else if (avatar instanceof Player && (bigSnowballEntity = BigSnowballEntity.findPushedBy((p = (Player)avatar).level(), p)) instanceof BigSnowballEntity) {
            BigSnowballEntity ball = bigSnowballEntity;
            if (SnowAnimations.pulling(p, ball)) {
                want = rollRaw;
            }
        } else if (SnowAnimations.isScooping(avatar.getId()) && scoopRaw != null) {
            want = scoopRaw;
        } else {
            Long until = THROW_UNTIL.get(avatar);
            if (until != null && SnowAnimations.ahead(until, 11)) {
                want = throwRaw;
            }
        }
        if (want == null) {
            return PlayState.STOP;
        }
        if (!ctrl.isActive()) {
            ctrl.forceAnimationReset();
        }
        return setter.setAnimation(want);
    }

    private static boolean pulling(Player p, BigSnowballEntity ball) {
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

    private static boolean loadAnimations() {
        Animation hold;
        Animation down;
        Animation lift;
        Animation aim;
        Animation bowl;
        Animation scoop;
        Animation carry = PlayerAnimResources.getAnimation((Identifier)CARRY);
        Animation charge = PlayerAnimResources.getAnimation((Identifier)CHARGE);
        Animation thrown = PlayerAnimResources.getAnimation((Identifier)THROW);
        Animation roll = PlayerAnimResources.getAnimation((Identifier)ROLL);
        Animation clash = PlayerAnimResources.getAnimation((Identifier)CLASH);
        if (clash != null && clash != clashAnim) {
            clashAnim = clash;
            clashRaw = RawAnimation.begin().thenPlayAndHold(clash);
        }
        if ((scoop = PlayerAnimResources.getAnimation((Identifier)SCOOP)) != null && scoop != scoopAnim) {
            scoopAnim = scoop;
            scoopRaw = RawAnimation.begin().thenLoop(scoop);
        }
        if ((bowl = PlayerAnimResources.getAnimation((Identifier)BOWL)) != null && bowl != bowlAnim) {
            bowlAnim = bowl;
            bowlRaw = RawAnimation.begin().thenPlay(bowl);
        }
        if ((aim = PlayerAnimResources.getAnimation((Identifier)AIM)) != null && aim != aimAnim) {
            aimAnim = aim;
            aimRaw = RawAnimation.begin().thenPlayAndHold(aim);
        }
        if ((lift = PlayerAnimResources.getAnimation((Identifier)LIFT)) != null && lift != liftAnim) {
            liftAnim = lift;
            liftRaw = RawAnimation.begin().thenPlayAndHold(lift);
        }
        if ((down = PlayerAnimResources.getAnimation((Identifier)PUT_DOWN)) != null && down != putDownAnim) {
            putDownAnim = down;
            putDownRaw = RawAnimation.begin().thenPlay(down);
        }
        if ((hold = PlayerAnimResources.getAnimation((Identifier)HOLD_FRONT)) != null && hold != holdAnim) {
            holdAnim = hold;
            holdRaw = RawAnimation.begin().thenLoop(hold);
        }
        if (carry == null || charge == null || thrown == null || roll == null) {
            return false;
        }
        if (carry != carryAnim || charge != chargeAnim || thrown != throwAnim || roll != rollAnim) {
            carryAnim = carry;
            chargeAnim = charge;
            throwAnim = thrown;
            rollAnim = roll;
            rollRaw = RawAnimation.begin().thenLoop(roll);
            carryRaw = RawAnimation.begin().thenLoop(carry);
            chargeRaw = RawAnimation.begin().thenLoop(charge);
            throwRaw = RawAnimation.begin().thenPlay(thrown);
        }
        return true;
    }

    static {
        LIFT_AT = new WeakHashMap<Avatar, Long>();
        PUT_DOWN_AT = new WeakHashMap<Avatar, Long>();
        SMALL_THROW_UNTIL = new WeakHashMap<Avatar, Long>();
        AIM_SIZE = new WeakHashMap<Avatar, Float>();
        CHEST_AT = new WeakHashMap<Avatar, Long>();
        CHEST_SIZE = new WeakHashMap<Avatar, Float>();
        THROW_LAYER = Snow.id("snow_throw_layer");
        QUICK_LEFT = Snow.id("quick_throw_left");
        QUICK_RIGHT = Snow.id("quick_throw_right");
        CLASH = Snow.id("snow_clash");
        SCOOP = Snow.id("snow_scoop");
        CLASHING = new HashMap<Integer, Long>();
        SCOOPING = new HashMap<Integer, Long>();
        WAS_CHARGING = new WeakHashMap<Avatar, Boolean>();
        THROW_UNTIL = new WeakHashMap<Avatar, Long>();
        PULLING = new WeakHashMap<Avatar, Boolean>();
        SHOW_ARMS = new FirstPersonConfiguration(true, true, false, false);
        SHOW_ARMS_ITEM = new FirstPersonConfiguration(true, true, true, false);
        ANGEL_LAYER = Snow.id("snow_angel_layer");
        ANGEL_FALL = Snow.id("snow_angel_fall");
        ANGEL_LIE = Snow.id("snow_angel_lie");
        ANGEL_UP = Snow.id("snow_angel_getup");
        OWN_PLAYED = new long[]{Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE};
        HAND_BALL_UNTIL = new WeakHashMap<Avatar, long[]>();
        CHARGED_TICKS = new WeakHashMap<Avatar, Integer>();
        CHARGED_SIZE = new WeakHashMap<Avatar, Float>();
        BOWL = Snow.id("bowl");
    }
}

