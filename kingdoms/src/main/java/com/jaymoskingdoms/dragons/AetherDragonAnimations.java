package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * The Aether Dragon's GeckoLib animations, the mod's own (renamed in {@code kingdoms/tools/gen_aether_dragon.py}). The
 * move controller follows the dragon's client-side easing: flying (beating, gliding or hovering), landing, walking or
 * standing. Server-started moves (the claw swipes, the feather volley, the thunder, the tail sweep) use the action
 * controller. Head look, climb pitch and the breath jaw are added by the renderer.
 */
public final class AetherDragonAnimations {
	/** Over this much of a state easing (0 to 1), its animation is the one played. */
	static final float SHOWN = 0.5F;
	/** Ticks to blend between movement states and into or out of an action. */
	static final int BLEND = 6, ACTION_BLEND = 4;
	/** Its ordinary wingbeat rate (radians of {@link WindDragon#flapPhase} a tick); a glide plays the beat this slowly. */
	static final float WINGBEAT_RATE = 0.32F, GLIDE_SPEED = 0.35F;
	/** Slower than this (blocks a tick, across) in the air, it hovers. */
	static final double HOVER_BELOW = 0.12;
	/** The walk plays at its authored speed at this walk speed, and never slower than the floor. */
	static final float WALK_AT = 0.6F, WALK_FLOOR = 0.4F;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	static final RawAnimation FLY = RawAnimation.begin().thenLoop("fly");
	static final RawAnimation HOVER = RawAnimation.begin().thenLoop("hover");
	static final RawAnimation LANDING = RawAnimation.begin().thenLoop("landing");
	static final RawAnimation CLAW_LEFT = RawAnimation.begin().thenPlay("claw_left");
	static final RawAnimation CLAW_RIGHT = RawAnimation.begin().thenPlay("claw_right");
	static final RawAnimation FEATHERS = RawAnimation.begin().thenPlay("feathers");
	static final RawAnimation THUNDER = RawAnimation.begin().thenPlay("thunder");
	static final RawAnimation TAIL_SPIN = RawAnimation.begin().thenPlay("tail_spin");

	private AetherDragonAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<AetherDragon>("move", BLEND, AetherDragonAnimations::move));
		controllers.add(new AnimationController<AetherDragon>("action", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("claw_left", CLAW_LEFT).triggerableAnim("claw_right", CLAW_RIGHT)
			.triggerableAnim("feathers", FEATHERS).triggerableAnim("thunder", THUNDER).triggerableAnim("tail_spin", TAIL_SPIN));
	}

	private static PlayState move(AnimationTest<AetherDragon> test) {
		AetherDragon dragon = test.animatable();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.flyAnim > SHOWN) {
			double across = Math.sqrt(Mth.square(dragon.getX() - dragon.xo) + Mth.square(dragon.getZ() - dragon.zo));
			if (dragon.glideAnim > SHOWN) {
				anim = FLY;
				speed = GLIDE_SPEED;
			} else if (across < HOVER_BELOW) {
				anim = HOVER;
			} else {
				anim = FLY;
				speed = (dragon.flapPhase - dragon.flapPhaseO) / WINGBEAT_RATE;
			}
		} else if (dragon.landAnim > 0.0F) {
			anim = LANDING;
		} else if (test.isMoving()) {
			anim = WALK;
			speed = Math.max(WALK_FLOOR, dragon.walkAnimation.speed() / WALK_AT);
		} else {
			// standing, sitting, or down after a crash: its standing idle (it has no sitting pose of its own)
			anim = IDLE;
			if (dragon.crashAnim > SHOWN || dragon.sitAnim > SHOWN) {
				speed = 0.5F;
			}
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
