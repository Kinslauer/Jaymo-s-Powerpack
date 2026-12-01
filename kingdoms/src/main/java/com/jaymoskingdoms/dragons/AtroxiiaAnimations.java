package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Atroxiia's GeckoLib animations: Saint's Dragons' own (Leon Saint's, used with his permission, {@link SaintsArt}). This
 * walker/swimmer has no flight states. Movement follows its client-side easing (its slither, its run, swimming or treading
 * water, settling down to sit, stunned when crashed; stood still, a grumble, a taunt, a sniff about or a flex opens each
 * idle in turn); the server-started slam, swipe, precise strike, Gungnir stab, devastating sweep, Helheim quake, bite and
 * lash use the action controller, with the flinch and the death.
 */
public final class AtroxiiaAnimations {
	static final float SHOWN = 0.5F;
	static final int BLEND = 5, ACTION_BLEND = 3;
	static final float WALK_AT = 0.45F, RUN_AT = 0.9F, SWIM_AT = 0.5F, RUN_WHEN = 0.65F;
	static final int IDLE_TICKS = 320, IDLE_OFFSET = 120;

	static final SaintsArt.Species ART = SaintsArt.ATROXIIA;
	static final RawAnimation[] IDLES = {SaintsArt.playThenLoop(ART, "grumble1", "idle"), SaintsArt.playThenLoop(ART, "taunt", "idle"),
		SaintsArt.playThenLoop(ART, "investigating", "idle"), SaintsArt.playThenLoop(ART, "grumble3", "idle"),
		SaintsArt.playThenLoop(ART, "flex", "idle"), SaintsArt.playThenLoop(ART, "grumble2", "idle")};
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.loop(ART, "stunned");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim");
	static final RawAnimation TREAD = SaintsArt.loop(ART, "swim_idle");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");

	private AtroxiiaAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<AtroxiiaDragon>("move", BLEND, AtroxiiaAnimations::move)));
		AnimationController<AtroxiiaDragon> action = new AnimationController<AtroxiiaDragon>("action", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("hurt", HURT).triggerableAnim("death", DEATH);
		for (int move = AtroxiiaDragon.SLAM_MOVE; move <= AtroxiiaDragon.LASH_MOVE; move++) {
			action.triggerableAnim(name(move), SaintsArt.play(ART, saints(move)));
		}
		controllers.add(SaintsSounds.heard(action));
	}

	private static String name(int move) {
		return switch (move) {
			case AtroxiiaDragon.SLAM_MOVE -> "slam";
			case AtroxiiaDragon.SWIPE_MOVE -> "swipe";
			case AtroxiiaDragon.STRIKE_MOVE -> "strike";
			case AtroxiiaDragon.GUNGNIR_MOVE -> "gungnir";
			case AtroxiiaDragon.SWEEP_MOVE -> "sweep";
			case AtroxiiaDragon.QUAKE_MOVE -> "quake";
			case AtroxiiaDragon.BITE_MOVE -> "bite";
			case AtroxiiaDragon.LASH_MOVE -> "lash";
			default -> throw new IllegalArgumentException("Unknown Atroxiia move " + move);
		};
	}

	/** Saint's animation for one of its moves. */
	private static String saints(int move) {
		return switch (move) {
			case AtroxiiaDragon.SLAM_MOVE -> "slam_right";
			case AtroxiiaDragon.SWIPE_MOVE -> "swipe_right";
			case AtroxiiaDragon.STRIKE_MOVE -> "precise_strike";
			case AtroxiiaDragon.GUNGNIR_MOVE -> "gungnir_stab";
			case AtroxiiaDragon.SWEEP_MOVE -> "devastating_sweep";
			case AtroxiiaDragon.QUAKE_MOVE -> "helheim_quake1";
			case AtroxiiaDragon.BITE_MOVE -> "underwater_bite";
			case AtroxiiaDragon.LASH_MOVE -> "slam_left";
			default -> throw new IllegalArgumentException("Unknown Atroxiia move " + move);
		};
	}

	private static PlayState move(AnimationTest<AtroxiiaDragon> test) {
		AtroxiiaDragon dragon = test.animatable();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.crashAnim > SHOWN) {
			anim = CRASH;
		} else if (dragon.swimAnim > SHOWN) {
			anim = test.isMoving() ? SWIM : TREAD;
			if (test.isMoving()) {
				speed = Math.max(0.6F, dragon.walkAnimation.speed() / SWIM_AT);
			}
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (test.isMoving()) {
			boolean running = dragon.walkAnimation.speed() > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, dragon.walkAnimation.speed() / (running ? RUN_AT : WALK_AT));
		} else {
			int cycle = (int) Math.floorDiv(dragon.tickCount + (long) IDLE_OFFSET, (long) IDLE_TICKS);
			anim = IDLES[Math.floorMod(cycle, IDLES.length)];
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
