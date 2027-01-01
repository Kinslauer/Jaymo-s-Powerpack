package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Ignivorus's GeckoLib animations: Saint's Dragons' own (Leon Saint's, used with his permission, {@link SaintsArt}). Its
 * moves are shown from the client's copy of {@link IgnivorusDragon#action} (as the old Kintsugi model read them), so no
 * animation is sent from the server. A {@code move} controller follows its easing: dying, flying (its wingbeat kept in
 * step with the dragon's stroke, its glide, hovering), crashed (stunned), swimming, sitting, just landed, walking or
 * running, or stood with a grumble opening each idle. An {@code action} controller plays its fireball volley (charged and
 * loosed, aloft or on the ground), the stamp that raises the magma pillars, the bite and the wing sweep, or his roar. A {@code hurt}
 * controller flinches it as a blow lands.
 */
public final class IgnivorusAnimations {
	static final float SHOWN = 0.5F;
	static final int BLEND = 6, ACTION_BLEND = 4;
	/** Saint's flap has this many wingbeats in it and lasts this long (seconds); played in step with our stroke. */
	static final float FLAP_BEATS = 5.0F, FLAP_SECONDS = 12.0F;
	static final float WALK_AT = 0.5F, RUN_AT = 1.0F, RUN_WHEN = 0.75F;
	static final int IDLE_TICKS = 300, IDLE_OFFSET = 60;

	static final SaintsArt.Species ART = SaintsArt.IGNIVORUS;
	static final RawAnimation[] IDLES = {SaintsArt.playThenLoop(ART, "grumble1", "idle"), SaintsArt.playThenLoop(ART, "grumble2", "idle"),
		SaintsArt.playThenLoop(ART, "grumble3", "idle")};
	static final RawAnimation IDLE = SaintsArt.loop(ART, "idle");
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation FLAP = SaintsArt.loop(ART, "flap");
	static final RawAnimation HOVER = SaintsArt.loop(ART, "fly_idle");
	static final RawAnimation GLIDE = SaintsArt.loop(ART, "glide");
	static final RawAnimation LANDED = SaintsArt.playThenLoop(ART, "landed", "idle");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.loop(ART, "stunned");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim");
	static final RawAnimation ROAR = SaintsArt.play(ART, "roar");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation VOLLEY_AIR = RawAnimation.begin().thenPlay(SaintsArt.name(ART, "fireball_level1_charge"))
		.thenPlay(SaintsArt.name(ART, "fireball_level1_shoots"));
	static final RawAnimation VOLLEY_GROUND = RawAnimation.begin().thenPlay(SaintsArt.name(ART, "fireball_level1_charge_ground"))
		.thenPlay(SaintsArt.name(ART, "fireball_level1_shoots_ground"));
	static final RawAnimation STAMP = SaintsArt.play(ART, "ignivorus_stomp_left");
	static final RawAnimation BITE = SaintsArt.play(ART, "bite");
	static final RawAnimation SWEEP = SaintsArt.play(ART, "wing_swipe_left");

	private IgnivorusAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<IgnivorusDragon>("move", BLEND, IgnivorusAnimations::move)));
		controllers.add(SaintsSounds.heard(new AnimationController<IgnivorusDragon>("action", ACTION_BLEND, IgnivorusAnimations::action)));
		controllers.add(SaintsSounds.heard(new AnimationController<IgnivorusDragon>("hurt", ACTION_BLEND, test -> {
			IgnivorusDragon dragon = test.animatable();
			return dragon.hurtTime > 0 && dragon.deathTime <= 0 ? test.setAndContinue(HURT) : PlayState.STOP;
		})));
	}

	private static PlayState action(AnimationTest<IgnivorusDragon> test) {
		IgnivorusDragon dragon = test.animatable();
		// (Saint's hatchling has none of these)
		if (dragon.deathTime > 0 || dragon.isBaby()) {
			return PlayState.STOP;
		}
		RawAnimation anim = switch (dragon.actionSeen) {
			case IgnivorusDragon.VOLLEY_MOVE -> dragon.flyAnim > SHOWN ? VOLLEY_AIR : VOLLEY_GROUND;
			case IgnivorusDragon.STAMP_MOVE -> STAMP;
			case IgnivorusDragon.BITE_MOVE -> BITE;
			case IgnivorusDragon.SWEEP_MOVE -> SWEEP;
			// Saint's roar only moves the neck and jaw, so it goes over whatever the rest is doing
			default -> dragon.roaring() ? ROAR : null;
		};
		if (anim == null) {
			// so the next move starts from its beginning
			if (test.controller().getCurrentRawAnimation() != null) {
				test.controller().reset();
			}
			return PlayState.STOP;
		}
		test.setControllerSpeed(anim == ROAR ? 1.0F : ART.pace(dragon.actionSeen, dragon.actionTicks(dragon.actionSeen)));
		return test.setAndContinue(anim);
	}

	private static PlayState move(AnimationTest<IgnivorusDragon> test) {
		IgnivorusDragon dragon = test.animatable();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.deathTime > 0) {
			anim = DEATH;
		} else if (dragon.flyAnim > SHOWN && dragon.isBaby()) {
			// it can't fly yet: falling, it runs on the air
			anim = RUN;
		} else if (dragon.flyAnim > SHOWN) {
			float beatsPerSecond = (dragon.flapPhase - dragon.flapPhaseO) / Mth.TWO_PI * 20.0F;
			if (dragon.glideAnim > SHOWN) {
				anim = GLIDE;
			} else if (!test.isMoving()) {
				anim = HOVER;
			} else {
				anim = FLAP;
				speed = beatsPerSecond * FLAP_SECONDS / FLAP_BEATS;
			}
		} else if (dragon.crashAnim > SHOWN) {
			anim = CRASH;
		} else if (dragon.swimAnim > SHOWN) {
			anim = SWIM;
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (dragon.landAnim > 0.0F && !dragon.isBaby()) {
			anim = LANDED;
		} else if (test.isMoving()) {
			boolean running = dragon.walkAnimation.speed() > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, dragon.walkAnimation.speed() / (running ? RUN_AT : WALK_AT));
		} else if (dragon.isBaby()) {
			anim = IDLE;
		} else {
			anim = IDLES[Math.floorMod(Math.floorDiv(dragon.tickCount + IDLE_OFFSET, IDLE_TICKS), IDLES.length)];
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
