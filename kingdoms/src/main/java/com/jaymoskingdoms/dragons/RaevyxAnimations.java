package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Raevyx's GeckoLib animations: Saint's Dragons' own (Leon Saint's, used with his permission, {@link SaintsArt}), picked
 * on the client from {@link RaevyxDragon#action} and its easing, so no animation is sent from the server. A {@code move}
 * controller: dying, flying (its wingbeat kept in step with the dragon's stroke, sprinting when it's fast, gliding,
 * hovering), crashed (stunned), swimming, sitting, just landed, walking or running, or stood with a grumble opening each
 * idle. An {@code action} controller plays its moves (gore, rend, roar, the storm call on the ground or aloft, the
 * lightning bite) and its beam while it breathes. A {@code hurt} controller flinches it as a blow lands.
 */
public final class RaevyxAnimations {
	static final float SHOWN = 0.5F;
	static final int BLEND = 6, ACTION_BLEND = 4;
	/** Saint's flap strokes once every 1.8 s (its clip holds four), its sprint every 1.03 s: played in step with our stroke; it sprints above this speed (blocks a tick). */
	static final float FLAP_SECONDS = 1.8F, SPRINT_SECONDS = 360.0F / 350.0F, SPRINT_WHEN = 0.9F;
	static final float WALK_AT = 0.5F, RUN_AT = 1.0F, RUN_WHEN = 0.75F;
	static final int IDLE_TICKS = 300, IDLE_OFFSET = 60;

	static final SaintsArt.Species ART = SaintsArt.RAEVYX;
	static final RawAnimation[] IDLES = {SaintsArt.playThenLoop(ART, "grumble1", "idle"), SaintsArt.playThenLoop(ART, "grumble2", "idle"),
		SaintsArt.playThenLoop(ART, "grumble3", "idle")};
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation FLAP = SaintsArt.loop(ART, "flap");
	static final RawAnimation SPRINT = SaintsArt.loop(ART, "sprint_flap");
	static final RawAnimation HOVER = SaintsArt.loop(ART, "fly_idle");
	static final RawAnimation GLIDE = SaintsArt.loop(ART, "fly_glide");
	static final RawAnimation GLIDE_DOWN = SaintsArt.loop(ART, "glide_down");
	static final RawAnimation LANDED = SaintsArt.playThenLoop(ART, "landed", "idle");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.loop(ART, "stunned");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation GORE = SaintsArt.play(ART, "horn_gore");
	static final RawAnimation REND = SaintsArt.play(ART, "ground_rend");
	static final RawAnimation ROAR = SaintsArt.play(ART, "roar");
	static final RawAnimation STORM = SaintsArt.play(ART, "summon_storm");
	static final RawAnimation STORM_AIR = SaintsArt.play(ART, "summon_storm_air");
	static final RawAnimation BITE = SaintsArt.play(ART, "lightning_bite");
	static final RawAnimation BEAM = RawAnimation.begin().thenPlay(SaintsArt.name(ART, "lightning_beam_start"))
		.thenLoop(SaintsArt.name(ART, "lightning_beaming"));

	private RaevyxAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<RaevyxDragon>("move", BLEND, RaevyxAnimations::move)));
		controllers.add(SaintsSounds.heard(new AnimationController<RaevyxDragon>("action", ACTION_BLEND, RaevyxAnimations::action)));
		controllers.add(SaintsSounds.heard(new AnimationController<RaevyxDragon>("hurt", ACTION_BLEND, test -> {
			RaevyxDragon dragon = test.animatable();
			return dragon.hurtTime > 0 && dragon.deathTime <= 0 ? test.setAndContinue(HURT) : PlayState.STOP;
		})));
	}

	private static PlayState action(AnimationTest<RaevyxDragon> test) {
		RaevyxDragon dragon = test.animatable();
		if (dragon.deathTime > 0) {
			return PlayState.STOP;
		}
		RawAnimation anim = switch (dragon.actionSeen) {
			case RaevyxDragon.GORE_MOVE -> GORE;
			case RaevyxDragon.REND_MOVE -> REND;
			case RaevyxDragon.ROAR_MOVE -> ROAR;
			case RaevyxDragon.STORM_MOVE -> STORM;
			case RaevyxDragon.STORM_AIR_MOVE -> STORM_AIR;
			case RaevyxDragon.BITE_MOVE -> BITE;
			default -> null;
		};
		if (anim == null && dragon.breathAnim > SHOWN) {
			// its beam: the jaws open and it pours out while it breathes
			test.setControllerSpeed(1.0F);
			return test.setAndContinue(BEAM);
		}
		if (anim == null) {
			// so the next move starts from its beginning
			if (test.controller().getCurrentRawAnimation() != null) {
				test.controller().reset();
			}
			return PlayState.STOP;
		}
		test.setControllerSpeed(ART.pace(dragon.actionSeen, dragon.actionTicks(dragon.actionSeen)));
		return test.setAndContinue(anim);
	}

	private static PlayState move(AnimationTest<RaevyxDragon> test) {
		RaevyxDragon dragon = test.animatable();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.deathTime > 0) {
			anim = DEATH;
		} else if (dragon.flyAnim > SHOWN) {
			float beatsPerSecond = (dragon.flapPhase - dragon.flapPhaseO) / Mth.TWO_PI * 20.0F;
			boolean falling = dragon.getDeltaMovement().y < -0.3;
			if (dragon.glideAnim > SHOWN) {
				anim = falling ? GLIDE_DOWN : GLIDE;
			} else if (!test.isMoving()) {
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
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (dragon.landAnim > 0.0F) {
			anim = LANDED;
		} else if (test.isMoving()) {
			boolean running = dragon.walkAnimation.speed() > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, dragon.walkAnimation.speed() / (running ? RUN_AT : WALK_AT));
		} else {
			anim = IDLES[Math.floorMod(Math.floorDiv(dragon.tickCount + IDLE_OFFSET, IDLE_TICKS), IDLES.length)];
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
