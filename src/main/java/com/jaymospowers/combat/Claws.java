package com.jaymospowers.combat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The claws' own set (Andy's fist and claw picks, 2026-12-17: "add new moves to fists and claws in the same way"): their own
 * rakes in place of the dagger's swings ({@code combo_claw.json}: rake down, level rakes from each side, a rising rip, and a
 * lunging two-hand thrust to finish), keyed in {@code tools/gen_weapon_stances.py} ({@code fiery_claw_*}). A claw in each hand
 * rakes hand about and ends in a double rake. Every rake leaves three thin parallel steel streaks, no glow. Sickles and kamas
 * count as claws for their stance but keep the dagger's swings: they are blades on a haft, not claws.
 */
public final class Claws {
	public static final String CLIPS = "jaymospowers:fiery_claw_";
	public static final String RAKE_DOWN = CLIPS + "one_handed_rake_down", RAKE_RIGHT = CLIPS + "one_handed_rake_level_right",
		RAKE_LEFT = CLIPS + "one_handed_rake_level_left", RIP = CLIPS + "one_handed_rising_rip", LUNGE = CLIPS + "two_handed_lunge",
		DOUBLE = CLIPS + "pair_double_rake";

	private Claws() {
	}

	/** Whether {@code stack} is a claw with the rakes: a claw kind, not a sickle or a kama. */
	public static boolean is(ItemStack stack) {
		if (stack.isEmpty() || WeaponKind.of(stack) != WeaponKind.CLAW) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return !path.contains("sickle") && !path.contains("kama");
	}

	/** Whether {@code body} holds a claw in each hand. */
	public static boolean pair(LivingEntity body) {
		return is(body.getMainHandItem()) && is(body.getOffhandItem());
	}

	/**
	 * The clip for the {@code blow}th blow (from 1) of a pair of claws' string, the finisher's if {@code finisher}: hand about
	 * (combat.DualWield#offTurn), raking down twice then level twice, and the double rake to finish, both claws at once.
	 */
	public static String pairClip(int blow, boolean finisher) {
		if (finisher) {
			return DOUBLE;
		}
		return Math.floorMod((blow - 1) / 2, 2) == 0 ? RAKE_DOWN : RAKE_RIGHT;
	}

	/** Whether {@code animation} is one of the claws' own. */
	public static boolean ours(String animation) {
		return animation.startsWith(CLIPS);
	}

	/** The streaks' shape ({@code BetterCombatClash.Bc#smear}) for a claw clip no attack lists. */
	public static String shape(String animation) {
		if (animation.equals(DOUBLE)) {
			return "rake_double";
		}
		if (animation.endsWith("rake_level_left")) {
			return "rake_level_left";
		}
		if (animation.endsWith("rake_level_right")) {
			return "rake_level";
		}
		if (animation.endsWith("rising_rip")) {
			return "rake_rising";
		}
		return animation.endsWith("rake_down") ? "rake" : "";
	}
}
