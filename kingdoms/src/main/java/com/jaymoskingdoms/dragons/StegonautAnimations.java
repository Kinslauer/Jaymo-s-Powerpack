package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Stegonaut's GeckoLib animations: Saint's Dragons' own (Leon Saint's, used with his permission, {@link SaintsArt}). It never
 * flies. A {@code move} controller picks the state from the dragon's client-side easing (crashed, swimming, sitting,
 * walking or running, or stood with a grumble opening each idle); a {@code hurt} controller plays the flinch; an
 * {@code action} controller plays the moves the server starts (chin slam, ground slam, the spit after ground eating, the
 * roar as Saint's flex, the bite, grazing as its eat, the tail sweep as its second ground slam) and the death.
 */
public final class StegonautAnimations {
	/** Over this much of an easing (0 to 1), its animation is the one played. */
	static final float SHOWN = 0.5F;
	static final int BLEND = 5, ACTION_BLEND = 3;
	/** The walk speeds Saint's walk and run are keyed at, and the speed it breaks into a run. */
	static final float WALK_AT = 0.5F, RUN_AT = 1.0F, RUN_WHEN = 0.72F;
	/** One idle loop (ticks; a grumble opens each) and how the grumbles fall. */
	static final int IDLE_TICKS = 260, IDLE_OFFSET = 100;

	static final SaintsArt.Species ART = SaintsArt.STEGONAUT;
	static final RawAnimation[] IDLES = {SaintsArt.playThenLoop(ART, "grumble1", "idle"), SaintsArt.playThenLoop(ART, "grumble2", "idle"),
		SaintsArt.playThenLoop(ART, "grumble3", "idle")};
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.playAndHold(ART, "down");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");

	private StegonautAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<StegonautDragon>("move", BLEND, StegonautAnimations::move)));
		controllers.add(SaintsSounds.heard(new AnimationController<StegonautDragon>("hurt", ACTION_BLEND, test -> PlayState.STOP).triggerableAnim("hurt", HURT)));
		AnimationController<StegonautDragon> action = new AnimationController<StegonautDragon>("action", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("death", DEATH).triggerableAnim("sweep", SaintsArt.play(ART, "ground_slam2"));
		for (int move = StegonautDragon.CHIN_SLAM; move <= StegonautDragon.GRAZE; move++) {
			action.triggerableAnim(name(move), SaintsArt.play(ART, saints(move)));
		}
		controllers.add(SaintsSounds.heard(action));
	}

	/** The animation of one of its moves ({@link StegonautDragon#action}). */
	static String name(int move) {
		return switch (move) {
			case StegonautDragon.CHIN_SLAM -> "chin_slam";
			case StegonautDragon.GROUND_SLAM -> "ground_slam";
			case StegonautDragon.CHEW -> "chew";
			case StegonautDragon.ROAR -> "roar";
			case StegonautDragon.BITE_MOVE -> "bite";
			case StegonautDragon.GRAZE -> "graze";
			default -> throw new IllegalArgumentException("Unknown Stegonaut move " + move);
		};
	}

	/** Saint's animation for one of its moves. */
	private static String saints(int move) {
		return switch (move) {
			case StegonautDragon.CHEW -> "ground_eating_shoot";
			case StegonautDragon.ROAR -> "flex";
			case StegonautDragon.GRAZE -> "eat";
			default -> name(move);
		};
	}

	private static PlayState move(AnimationTest<StegonautDragon> test) {
		StegonautDragon dragon = test.animatable();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.crashAnim > SHOWN) {
			anim = CRASH;
		} else if (dragon.swimAnim > SHOWN) {
			anim = SWIM;
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (test.isMoving()) {
			boolean running = dragon.walkAnimation.speed() > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, dragon.walkAnimation.speed() / (running ? RUN_AT : WALK_AT));
		} else {
			// a grumble opens each loop, one of Saint's three in turn
			anim = IDLES[Math.floorMod(Math.floorDiv(dragon.tickCount + IDLE_OFFSET, IDLE_TICKS), IDLES.length)];
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
