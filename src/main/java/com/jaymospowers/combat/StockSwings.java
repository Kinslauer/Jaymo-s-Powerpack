package com.jaymospowers.combat;

import java.util.Map;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * (2026-12-17, Andy's weapon animation picks: "all weapons and swings should adopt these better animations") Better
 * Combat's stock swings, on whatever weapon throws them (ours, other mods', its own presets), are drawn as our hand-keyed
 * ones of the same shape as they are thrown: one-handed ones as the one-handed sword's ({@code fiery_blade_*}), two-handed
 * ones as the longsword's and the greatsword's, and a polearm's as the polearm set ({@code fiery_pole_two_handed_*}),
 * keyed in {@code tools/gen_weapon_stances.py}. Daggers, claws and fists keep theirs (a reverse grip or a fist would turn
 * into a sword's), as do swings with no match (the spin, the switch-blade flip, the punch). A swing whose blow lands well
 * off the middle of its clip keeps its own too, since ours land at the middle.
 */
public final class StockSwings {
	/** Ours land at the middle of the clip; a stock swing landing further off it than this keeps its own clip. */
	static final float UPSWING_SLACK = 0.15F;
	private static final String BC = "bettercombat:", OURS = "jaymospowers:fiery_";
	private static final Map<String, String> ONE = Map.of(
		"one_handed_slash_horizontal_right", "blade_one_handed_slash_horizontal_right",
		"one_handed_swipe_horizontal_right", "blade_one_handed_slash_horizontal_right",
		"one_handed_slash_horizontal_left", "blade_one_handed_slash_horizontal_left",
		"one_handed_stab", "blade_one_handed_stab",
		"one_handed_uppercut_right", "blade_one_handed_uppercut_right",
		"one_handed_slam", "blade_one_handed_slam");
	private static final Map<String, String> TWO = Map.of(
		"two_handed_slash_horizontal_right", "longsword_two_handed_slash_horizontal_right",
		"two_handed_slash_horizontal_left", "longsword_two_handed_slash_horizontal_left",
		"two_handed_slash_vertical_right", "longsword_two_handed_slash_vertical",
		"two_handed_slash_vertical_left", "longsword_two_handed_slash_vertical",
		"two_handed_stab_right", "longsword_two_handed_stab_right",
		"two_handed_stab_left", "longsword_two_handed_stab_right",
		"two_handed_slam", "longsword_two_handed_overhead",
		"two_handed_slam_heavy", "greatblade_two_handed_slam_heavy");
	private static final Map<String, String> POLE = Map.of(
		"one_handed_stab", "pole_two_handed_stab_right",
		"two_handed_stab_right", "pole_two_handed_stab_right",
		"two_handed_stab_left", "pole_two_handed_stab_right",
		"two_handed_slash_horizontal_right", "pole_two_handed_slash_horizontal_right",
		"two_handed_slash_horizontal_left", "pole_two_handed_slash_horizontal_left",
		"two_handed_slash_vertical_right", "pole_two_handed_slash_vertical",
		"two_handed_slash_vertical_left", "pole_two_handed_slash_vertical",
		"two_handed_slam", "pole_two_handed_slash_vertical",
		"two_handed_slam_heavy", "pole_two_handed_slash_vertical");

	private StockSwings() {
	}

	/** The clip {@code holder} draws for {@code animation} thrown with {@code held} at {@code upswing}: ours, or its own. */
	public static String remap(LivingEntity holder, ItemStack held, String animation, double upswing) {
		if (animation == null || !animation.startsWith(BC) || Math.abs(upswing - 0.5) > UPSWING_SLACK) {
			return animation;
		}
		WeaponKind kind = WeaponKind.of(held);
		if (kind == null || kind == WeaponKind.DAGGER || kind == WeaponKind.CLAW || kind == WeaponKind.FIST) {
			return animation;
		}
		String stock = animation.substring(BC.length());
		boolean pole = kind == WeaponKind.SPEAR || kind == WeaponKind.POLEARM || kind == WeaponKind.POLEHAMMER || kind == WeaponKind.STAFF;
		String ours = (pole ? POLE : stock.startsWith("one_") ? ONE : TWO).get(stock);
		return ours == null ? animation : OURS + ours;
	}

	/** For Kingdoms' NPCs (by reflection): the same, for a mob. */
	public static String npcClip(LivingEntity mob, ItemStack held, String animation, double upswing) {
		return remap(mob, held, animation, upswing);
	}

	/** The smear shape ({@code BetterCombatClash.Bc#smear}) for one of our clips that no attack lists: its fast cuts only. */
	public static String shape(String animation) {
		if (animation.contains("slash_horizontal_left")) {
			return "level_left";
		}
		if (animation.contains("slash_horizontal_right")) {
			return "level";
		}
		if (animation.contains("slash_vertical")) {
			return "cut";
		}
		return animation.contains("uppercut") ? "rising" : "";
	}
}
