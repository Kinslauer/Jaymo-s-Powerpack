package com.jaymoskitchen.client.snow.anim;

import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;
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
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The snow clips played through Player Animation Library. The only snow class besides {@link PalFirstPerson} that touches
 * it: {@link SnowAnimations} calls in here only when the library is installed.
 */
final class PalSnow {
    static final int PRIORITY = 3000;
    static final Identifier LAYER = Snow.id("snowball_layer"), LEFT_LAYER = Snow.id("barrage_left"), RIGHT_LAYER = Snow.id("barrage_right"),
        THROW_LAYER = Snow.id("snow_throw_layer"), ANGEL_LAYER = Snow.id("snow_angel_layer");
    private static final Identifier CARRY = Snow.id("carry_overhead"), CHARGE = Snow.id("charge_overhead"), THROW = Snow.id("throw_overhead"),
        ROLL = Snow.id("snow_roll"), HOLD_FRONT = Snow.id("hold_front"), AIM = Snow.id("snow_charge"), LIFT = Snow.id("lift_overhead"),
        PUT_DOWN = Snow.id("put_down"), CLASH = Snow.id("snow_clash"), SCOOP = Snow.id("snow_scoop"), BOWL = Snow.id("bowl"),
        ANGEL_FALL = Snow.id("snow_angel_fall"), ANGEL_LIE = Snow.id("snow_angel_lie"), ANGEL_UP = Snow.id("snow_angel_getup");
    private static final FirstPersonConfiguration SHOW_ARMS = new FirstPersonConfiguration(true, true, false, false);
    private static final FirstPersonConfiguration SHOW_ARMS_ITEM = new FirstPersonConfiguration(true, true, true, false);

    private static Animation carryAnim, chargeAnim, throwAnim, rollAnim, aimAnim, liftAnim, putDownAnim, holdAnim, clashAnim, scoopAnim, bowlAnim, angelLie;
    private static RawAnimation carryRaw, chargeRaw, throwRaw, rollRaw, aimRaw, liftRaw, putDownRaw, holdRaw, clashRaw, scoopRaw, bowlRaw, angelDownRaw, angelUpRaw;

    private PalSnow() {
    }

    static void init() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, PRIORITY, avatar -> {
            PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> PalSnow.pick(avatar, ctrl, setter));
            controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            controller.setFirstPersonConfiguration(SHOW_ARMS_ITEM);
            return controller;
        });
        for (Identifier id : new Identifier[]{LEFT_LAYER, RIGHT_LAYER}) {
            PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(id, PRIORITY + 1, avatar -> {
                PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> PlayState.STOP);
                controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
                controller.setFirstPersonConfiguration(SHOW_ARMS);
                return controller;
            });
        }
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(THROW_LAYER, PRIORITY + 1, avatar -> {
            PlayerAnimationController controller = new PlayerAnimationController(avatar, (ctrl, state, setter) -> PlayState.STOP);
            controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            controller.setFirstPersonConfiguration(SHOW_ARMS_ITEM);
            return controller;
        });
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(ANGEL_LAYER, PRIORITY + 2, avatar -> {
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

    static boolean isActive(Avatar player, Identifier layer) {
        IAnimation playing = PlayerAnimationAccess.getPlayerAnimationLayer(player, layer);
        return playing != null && playing.isActive();
    }

    static void trigger(Avatar player, Identifier layer, Identifier clip) {
        if (PlayerAnimationAccess.getPlayerAnimationLayer(player, layer) instanceof PlayerAnimationController controller) {
            controller.triggerAnimation(clip);
        }
    }

    private static PlayState pick(Avatar avatar, AnimationController ctrl, AnimationController.AnimationSetter setter) {
        Player p;
        BigSnowballEntity bigSnowballEntity;
        boolean charging;
        if (!PalSnow.loadAnimations()) {
            return PlayState.STOP;
        }
        ItemStack main = avatar.getMainHandItem();
        boolean big = SnowballChunkItem.isTwoHanded(main);
        boolean bl = charging = big && avatar.isUsingItem();
        if (Boolean.TRUE.equals(SnowAnimations.WAS_CHARGING.get(avatar)) && !charging && SnowAnimations.CHARGED_TICKS.getOrDefault(avatar, 0) >= 5) {
            SnowAnimations.THROW_UNTIL.put(avatar, SnowAnimations.worldTime() + 11L);
        }
        if (charging) {
            SnowAnimations.CHARGED_TICKS.put(avatar, avatar.getTicksUsingItem());
            SnowAnimations.CHARGED_SIZE.put(avatar, Float.valueOf(SnowballChunkItem.getSize(main)));
        }
        SnowAnimations.WAS_CHARGING.put(avatar, charging);
        if (SnowAnimations.isThrowingBig(avatar) && !SnowAnimations.isClashing(avatar.getId())) {
            if (!ctrl.isActive()) {
                ctrl.forceAnimationReset();
            }
            boolean bowl = bowlRaw != null && SnowAnimations.CHARGED_SIZE.getOrDefault(avatar, Float.valueOf(0.0f)).floatValue() >= 5.0f;
            return setter.setAnimation(bowl ? bowlRaw : throwRaw);
        }
        boolean aiming = !big && avatar.isUsingItem() && main.is(ModItems.SNOWBALL_CHUNK);
        RawAnimation want = null;
        if (SnowAnimations.isClashing(avatar.getId()) && clashRaw != null) {
            want = clashRaw;
        } else if (charging) {
            want = chargeRaw;
        } else if (big) {
            want = liftRaw != null && SnowAnimations.recent(SnowAnimations.LIFT_AT, avatar, 10) ? liftRaw : carryRaw;
        } else if (holdRaw != null && SnowAnimations.holdsInBothArms(avatar)) {
            want = holdRaw;
        } else if (aiming && aimRaw != null) {
            want = aimRaw;
        } else if (putDownRaw != null && SnowAnimations.recent(SnowAnimations.PUT_DOWN_AT, avatar, 14)) {
            want = putDownRaw;
        } else if (avatar instanceof Player && (bigSnowballEntity = BigSnowballEntity.findPushedBy((p = (Player)avatar).level(), p)) instanceof BigSnowballEntity) {
            BigSnowballEntity ball = bigSnowballEntity;
            if (SnowAnimations.pulling(p, ball)) {
                want = rollRaw;
            }
        } else if (SnowAnimations.isScooping(avatar.getId()) && scoopRaw != null) {
            want = scoopRaw;
        } else {
            Long until = SnowAnimations.THROW_UNTIL.get(avatar);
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
}
