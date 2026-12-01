package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import net.minecraft.util.Mth;

/**
 * Varasuchus's GeckoLib animations: Saint's Dragons' own (Leon Saint's, used with his permission, {@link SaintsArt}). A
 * {@code move} controller follows its client-side easing: on four legs it walks and runs, risen onto its hind legs it has
 * Saint's second stance (idle, walk and run), it treads water and strokes faster under way, settles down to sit, and stood
 * still a grumble or a sniff about opens each idle in turn. An {@code action} controller plays the moves the server starts
 * ({@link VarasuchusDragon#action}), each as {@code <move>_up} when it's upright, and a flinch and its death.
 */
public final class VarasuchusAnimations {
	static final float SHOWN = 0.5F;
	static final int BLEND = 5, ACTION_BLEND = 3;
	/** The walk speeds the walk and the run are keyed at, and over which it runs. */
	static final float WALK_AT = 0.45F, RUN_AT = 0.9F, RUN_WHEN = 0.7F;
	/** Swimming: how much quicker its strokes come at full speed. */
	static final float STROKE_RUN = 1.75F;
	/** The idle cycle (ticks) and how far into it a dragon starts. */
	static final int IDLE_TICKS = 300, IDLE_OFFSET = 140;

	static final SaintsArt.Species ART = SaintsArt.VARASUCHUS;
	static final RawAnimation[] IDLES = {SaintsArt.playThenLoop(ART, "grumble1", "idle"), SaintsArt.playThenLoop(ART, "investigating", "idle"),
		SaintsArt.playThenLoop(ART, "grumble2", "idle"), SaintsArt.playThenLoop(ART, "grumble3", "idle")};
	static final RawAnimation WALK = SaintsArt.loop(ART, "walk");
	static final RawAnimation RUN = SaintsArt.loop(ART, "run");
	static final RawAnimation STAND = SaintsArt.loop(ART, "idle2");
	static final RawAnimation STAND_WALK = SaintsArt.loop(ART, "walk2");
	static final RawAnimation STAND_RUN = SaintsArt.loop(ART, "run2");
	static final RawAnimation SIT = SaintsArt.playThenLoop(ART, "down", "sit");
	static final RawAnimation CRASH = SaintsArt.playAndHold(ART, "down");
	static final RawAnimation SWIM = SaintsArt.loop(ART, "swim_idle");
	static final RawAnimation HURT = SaintsArt.play(ART, "hurt");
	static final RawAnimation DEATH = SaintsArt.playAndHold(ART, "die");

	private VarasuchusAnimations() {
	}

	static void register(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(SaintsSounds.heard(new AnimationController<VarasuchusDragon>("move", BLEND, VarasuchusAnimations::move)));
		AnimationController<VarasuchusDragon> action = new AnimationController<VarasuchusDragon>("action", ACTION_BLEND, test -> PlayState.STOP)
			.triggerableAnim("hurt", HURT).triggerableAnim("death", DEATH);
		for (int move = VarasuchusDragon.CLAW_MOVE; move <= VarasuchusDragon.SWEEP_MOVE; move++) {
			String name = name(move);
			action.triggerableAnim(name, SaintsArt.play(ART, saints(move, false)));
			action.triggerableAnim(name + "_up", SaintsArt.play(ART, saints(move, true)));
		}
		controllers.add(SaintsSounds.heard(action));
	}

	/** A move's animation: its name, with {@code _up} when it's made upright. */
	static String name(int move, boolean upright) {
		return name(move) + (upright ? "_up" : "");
	}

	private static String name(int move) {
		return switch (move) {
			case VarasuchusDragon.CLAW_MOVE -> "claw";
			case VarasuchusDragon.HORN_MOVE -> "horn";
			case VarasuchusDragon.DASH_MOVE -> "dash";
			case VarasuchusDragon.BARRAGE_MOVE -> "barrage";
			case VarasuchusDragon.SHIFT_MOVE -> "shift";
			case VarasuchusDragon.GUARD_MOVE -> "guard";
			case VarasuchusDragon.PARRY_MOVE -> "parry";
			case VarasuchusDragon.RAGE_MOVE -> "rage";
			case VarasuchusDragon.BITE_MOVE -> "bite";
			case VarasuchusDragon.SWEEP_MOVE -> "sweep";
			default -> throw new IllegalArgumentException("Unknown Varasuchus move " + move);
		};
	}

	/** Saint's animation for one of its moves, on four legs or upright. */
	private static String saints(int move, boolean upright) {
		return switch (move) {
			case VarasuchusDragon.CLAW_MOVE -> upright ? "claw_right" : "claw_left";
			case VarasuchusDragon.HORN_MOVE -> "horn_gore";
			case VarasuchusDragon.DASH_MOVE -> upright ? "phase2_dash_left" : "run_and_claw_left";
			case VarasuchusDragon.BARRAGE_MOVE -> "slash_barrage";
			case VarasuchusDragon.SHIFT_MOVE -> "phase2_dash_right";
			case VarasuchusDragon.GUARD_MOVE -> "tailguard";
			case VarasuchusDragon.PARRY_MOVE -> "tailguard_parry";
			case VarasuchusDragon.RAGE_MOVE -> "flex";
			case VarasuchusDragon.BITE_MOVE -> upright ? "bite2" : "bite";
			case VarasuchusDragon.SWEEP_MOVE -> upright ? "tail_attack_left" : "tail_swipe_left";
			default -> throw new IllegalArgumentException("Unknown Varasuchus move " + move);
		};
	}

	private static PlayState move(AnimationTest<VarasuchusDragon> test) {
		VarasuchusDragon dragon = test.animatable();
		float walk = dragon.walkAnimation.speed();
		float speed = 1.0F;
		RawAnimation anim;
		if (dragon.crashAnim > SHOWN) {
			anim = CRASH;
		} else if (dragon.swimAnim > SHOWN) {
			anim = SWIM;
			speed = 1.0F + Math.min(walk, 1.0F) * STROKE_RUN;
		} else if (dragon.sitAnim > SHOWN) {
			anim = SIT;
		} else if (dragon.standAnim > SHOWN) {
			boolean running = walk > RUN_WHEN;
			anim = !test.isMoving() ? STAND : running ? STAND_RUN : STAND_WALK;
			if (test.isMoving()) {
				speed = Math.max(0.4F, walk / (running ? RUN_AT : WALK_AT));
			}
		} else if (test.isMoving()) {
			boolean running = walk > RUN_WHEN;
			anim = running ? RUN : WALK;
			speed = Math.max(0.4F, walk / (running ? RUN_AT : WALK_AT));
		} else {
			anim = IDLES[Math.floorMod(Math.floorDiv(dragon.tickCount + IDLE_OFFSET, IDLE_TICKS), IDLES.length)];
		}
		test.setControllerSpeed(Mth.clamp(speed, 0.2F, 3.0F));
		return test.setAndContinue(anim);
	}
}
