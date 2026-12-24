package com.jaymoskingdoms.films;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import java.util.HashMap;
import java.util.Map;

/**
 * The humanoid move library's names ({@code kingdoms/tools/humanoid_moves.py} writes the animations themselves, into
 * every body that has its bones: the film actor, the draugr). Loops are picked by a body's "move" controller; the rest
 * are started on its "action" controller by name, a held pose staying until the next move or {@code stopTriggeredAnim}.
 */
public final class Moves {
	/**
	 * Loops: standing, a fighting stance, a walk, a run, a low sprint, the dead's drag, a rout, climbing out of the ground,
	 * hung in the air from cords. (And two more, by their names: "spent_knees" and "spent_brow", a man who has just stamped
	 * a fire out with his hands on his knees, or an arm across his brow.)
	 */
	public static final String IDLE = "idle", GUARD = "guard", WALK = "walk", RUN = "run", SPRINT = "sprint", SHAMBLE = "shamble", FLEE = "flee",
		CLAW_UP = "claw_up", HANG = "hang";
	/**
	 * One-off moves, over when they're done. The last eighteen are ways of stamping a fire out, what the legs do and what
	 * the arms do meanwhile ("stamp_wide": the right boot brought down, arms flung wide), so no two men at it look alike.
	 */
	public static final String[] ONCE = {"swing_across", "swing_down", "swing_back", "block", "stagger", "rise", "cast_right", "cast_left", "cast_push", "cast_push_left", "cast_draw", "cast_sweep",
		"tree_flip", "dodge_roll", "stamp_wide", "hop_up", "trample_pump", "scuff_low", "stamp_high_face", "grind_low", "stamp_pump", "scuff_wide", "hop_wide", "trample_face",
		"stamp_high_up", "grind_wide", "stamp_high_pump", "stamp_low", "stamp_high_wide", "scuff_pump", "grind_face", "stamp_up"};
	/** Moves that end held. */
	public static final String[] HOLD = {"overhead", "chop", "wind_side", "behead", "wind_high", "hew", "thrust", "kneel", "kneel_up", "kneel_bow", "maimed", "impaled", "death_back",
		"death_front", "death_drop", "death_headless", "summon", "cast_both", "cast_ward", "cast_high", "cast_blade", "cast_raise", "cast_ground", "cast_give", "point", "disarm",
		"disarmed", "lunge", "look_about", "look_round", "sling", "glide", "charge_fork", "drum_right", "drum_left", "horn_blow", "bear_standard", "ride",
		"ride_leap", "teaser_knight", "teaser_knight_out", "town_sit", "town_sit_hand", "town_bow", "town_read", "town_lead", "town_carry", "town_look_up",
		"town_chained", "town_leap", "town_tame"};
	/**
	 * Moves that go round until they are let go of (the teaser's hosts, tools/teaser_moves.py): a spear levelled at the
	 * run, a weapon held high and shaken, a weapon shaken overhead on the march. Each is the upper body's alone. And the
	 * city's people at their work and their feast ("town_": hoeing, talking, selling, hammering, cheering, clapping, the
	 * dance round the fire, the fool's caper).
	 */
	public static final String[] ROUND = {"charge_level", "charge_level_low", "charge_raise", "host_shake", "town_hoe", "town_talk", "town_sell", "town_hammer",
		"town_cheer", "town_clap", "town_dance", "town_caper"};
	/** How fast each moving loop carries a body of ordinary size at its own pace (blocks a second). */
	private static final Map<String, Double> PACE = Map.of(WALK, 1.4, RUN, 3.5, SPRINT, 5.6, SHAMBLE, 1.6, FLEE, 4.0);
	private static final Map<String, RawAnimation> LOOPS = new HashMap<>();

	private Moves() {
	}

	/** The looping animation {@code name}. */
	public static RawAnimation loop(String name) {
		return LOOPS.computeIfAbsent(name, n -> RawAnimation.begin().thenLoop(n));
	}

	/** How fast to play the loop {@code name} for a body of {@code scale} covering {@code speed} blocks a tick. */
	public static float rate(String name, double speed, double scale) {
		Double pace = PACE.get(name);
		return pace == null ? 1.0F : (float)Math.clamp(speed * 20.0 / (pace * Math.max(0.1, scale)), 0.5, 2.4);
	}

	/** Gives an "action" controller every one-off and held move of the library, each started by its name. */
	/** The cloak coming apart into its ribbons (they wind round the body and fly loose), and winding back over it to set whole: how long each takes (ticks). */
	public static final String CLOAK_PART = "cloak_part", CLOAK_FORM = "cloak_form";
	public static final int CLOAK_PART_TICKS = 12, CLOAK_FORM_TICKS = 14;

	/** Gives a "cloak" controller the cloak's two moves. */
	public static <T extends GeoAnimatable> AnimationController<T> cloak(AnimationController<T> controller) {
		return controller.triggerableAnim(CLOAK_PART, RawAnimation.begin().thenPlay(CLOAK_PART))
			.triggerableAnim(CLOAK_FORM, RawAnimation.begin().thenPlayAndHold(CLOAK_FORM));
	}

	public static <T extends GeoAnimatable> AnimationController<T> actions(AnimationController<T> controller) {
		for (String name : ONCE) {
			controller.triggerableAnim(name, RawAnimation.begin().thenPlay(name));
		}
		for (String name : HOLD) {
			controller.triggerableAnim(name, RawAnimation.begin().thenPlayAndHold(name));
		}
		for (String name : ROUND) {
			controller.triggerableAnim(name, RawAnimation.begin().thenLoop(name));
		}
		return controller;
	}
}
