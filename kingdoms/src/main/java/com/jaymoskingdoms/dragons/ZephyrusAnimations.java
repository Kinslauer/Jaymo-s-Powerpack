package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Zephyrus's GeckoLib animations: Saint's Sylvestria's own (Leon Saint's, used with his permission, {@link SaintsArt}),
 * picked on the client from its easing. A {@code move} controller: dying, flying (its wingbeat kept in step with the dragon's
 * stroke, quicker when it's fast, gliding, hovering), swimming or lying in the water, settled down (and knocked down), just
 * landed, crouched for someone climbing its wing, walking or running, or stood leaning on its wings. An {@code action}
 * controller plays over it: its wings flung open to roar, warn someone off or stretch, and the bite and the sweep when the
 * server starts them. A {@code hurt} controller flinches it as a blow lands.
 * <p>
 * A hatchling is Saint's own little one, with its own animations under the same names: it has no others, so it only stands,
 * walks, runs, swims, sits and dies (falling, it runs on the air).
 */
public final class ZephyrusAnimations {
	/** Over this much of an easing (0 to 1), its animation is the one played. */
	static final float SHOWN = 0.5F;
	static final int BLEND = 6, ACTION_BLEND = 4;
	/** Seconds of one wingbeat in Saint's flap (and its hover), and in its sprint; it sprints above this speed (blocks a tick). */
	static final float FLAP_SECONDS = 1.0F, SPRINT_SECONDS = 0.75F, SPRINT_WHEN = 0.9F;
	static final float WALK_AT = 0.5F, RUN_AT = 1.0F, RUN_WHEN = 0.75F;
	/** Lying still in the water it only stirs. */
	static final float DRIFT = 0.35F;
	/** A stretch is slower than a warning, and a bite's snap quicker than Saint's chewing. */
	static final float STRETCH_PACE = 0.8F;
	static final double BITE_PACE = 2.0, SWEEP_PACE = 1.5;
	/** Every so many ticks stood still, a grumble. */
	static final int GRUMBLE_EVERY = 300, GRUMBLE_TICKS = 24;

	static final SaintsArt.Species ART = SaintsArt.SYLVESTRIA;
	static final RawAnimation IDLE = SaintsArt.loop(ART, "idle");
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation CROUCH = SaintsArt.loop(ART, "prowl");
	static final RawAnimation FLAP = SaintsArt.loop(ART, "flap");
	static final RawAnimation SPRINT = SaintsArt.loop(ART, "sprint_flap");
	static final RawAnimation HOVER = SaintsArt.loop(ART, "fly_idle");
	static final RawAnimation GLIDE = SaintsArt.loop(ART, "fly_glide");
	static final RawAnimation GLIDE_DOWN = SaintsArt.loop(ART, "glide_down");
	static final RawAnimation LANDED = SaintsArt.playThenLoop(ART, "landed", "idle");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.playThenLoop(ART, "fall_asleep", "sleep");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation GRUMBLE = SaintsArt.play(ART, "grumble1");
	static final RawAnimation FLARE = SaintsArt.play(ART, "feather_flare");
	static final RawAnimation FLARE_AIR = SaintsArt.play(ART, "feather_flare_air");
	static final RawAnimation BITE = SaintsArt.play(ART, "eat");

	private ZephyrusAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<ZephyrusDragon>("move", BLEND, ZephyrusAnimations::move)));
		controllers.add(SaintsSounds.heard(new AnimationController<ZephyrusDragon>("action", ACTION_BLEND, ZephyrusAnimations::action)));
		// (a bite is its head and jaw alone, over whatever the rest of it is doing; the sweep is its whole body)
		controllers.add(new AnimationController<ZephyrusDragon>("bite", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("bite", BITE).setAnimationSpeed(BITE_PACE));
		controllers.add(new AnimationController<ZephyrusDragon>("sweep", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("sweep", FLARE).triggerableAnim("sweep_air", FLARE_AIR).setAnimationSpeed(SWEEP_PACE));
		controllers.add(new AnimationController<ZephyrusDragon>("hurt", ACTION_BLEND, test -> {
			ZephyrusDragon dragon = test.animatable();
			return dragon.hurtTime > 0 && dragon.deathTime <= 0 && !dragon.isBaby() ? test.setAndContinue(HURT) : PlayState.STOP;
		}));
	}

	/** Its wings open: to roar or warn somebody off, and (slower) for a stretch. Stood still a while, a grumble. */
	private static PlayState action(AnimationTest<ZephyrusDragon> test) {
		ZephyrusDragon dragon = test.animatable();
		RawAnimation anim = null;
		float speed = 1.0F;
		if (!dragon.isBaby() && dragon.deathTime <= 0 && dragon.flyAnim <= SHOWN && dragon.swimAnim <= SHOWN && dragon.sitAnim <= SHOWN
			&& dragon.crashAnim <= SHOWN && !dragon.crouchSeen) {
			if (dragon.roaring()) {
				anim = FLARE;
			} else if (dragon.stretching()) {
				anim = FLARE;
				speed = STRETCH_PACE;
			} else if (!test.isMoving() && Math.floorMod(dragon.tickCount + dragon.getId() * 37, GRUMBLE_EVERY) < GRUMBLE_TICKS) {
				anim = GRUMBLE;
			}
		}
		if (anim == null) {
			// so the next one starts from its beginning
			if (test.controller().getCurrentRawAnimation() != null) {
				test.controller().reset();
			}
			return PlayState.STOP;
		}
		test.setControllerSpeed(speed);
		return test.setAndContinue(anim);
	}

	private static PlayState move(AnimationTest<ZephyrusDragon> test) {
		ZephyrusDragon dragon = test.animatable();
		boolean young = dragon.isBaby();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.deathTime > 0) {
			anim = DEATH;
		} else if (dragon.flyAnim > SHOWN && young) {
			anim = RUN;
		} else if (dragon.flyAnim > SHOWN) {
			float beatsPerSecond = (dragon.flapPhase - dragon.flapPhaseO) / Mth.TWO_PI * 20.0F;
			if (dragon.glideAnim > SHOWN) {
				anim = dragon.getDeltaMovement().y < -0.3 ? GLIDE_DOWN : GLIDE;
			} else if (!test.isMoving() || dragon.breathAnim > SHOWN) {
				anim = HOVER;
				speed = beatsPerSecond * FLAP_SECONDS;
			} else if (dragon.getDeltaMovement().horizontalDistance() > SPRINT_WHEN) {
				anim = SPRINT;
				speed = beatsPerSecond * SPRINT_SECONDS;
			} else {
				anim = FLAP;
				speed = beatsPerSecond * FLAP_SECONDS;
			}
		} else if (dragon.crashAnim > SHOWN) {
			anim = CRASH;
		} else if (dragon.swimAnim > SHOWN) {
			anim = SWIM;
			speed = test.isMoving() ? 1.0F : DRIFT;
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (dragon.landAnim > 0.0F && !young) {
			anim = LANDED;
		} else if (dragon.crouchSeen && !young) {
			anim = CROUCH;
		} else if (test.isMoving()) {
			boolean running = dragon.walkAnimation.speed() > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, dragon.walkAnimation.speed() / (running ? RUN_AT : WALK_AT));
		} else {
			anim = IDLE;
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
