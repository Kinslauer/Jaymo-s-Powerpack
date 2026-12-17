package com.jaymospowers.combat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The longsword's own animation set (Andy, 2026-12-17, after a sword showcase clip: "weapon animations in first and third
 * person akin to these, especially the longsword"; ideas from its frames only). From his pick page: its own stance, guards,
 * parries, draw and inspect ({@code tools/gen_weapon_stances.py}, the {@code fiery_longsword_*} clips), its own swings in
 * both hands by default and a one-handed set of its own on the Grip switch, a thin steel smear on its fast cuts and a small
 * roll of the view on its heavy blows and finishers. Swings keep today's pace: each clip is stretched to the swing's time.
 */
public final class Longswords {
	/** The two-handed swings' clips ({@code combo_longsword.json}); the one-handed set is the same name with {@code one_handed}. */
	public static final String TWO_HANDED = "jaymospowers:fiery_longsword_two_handed_";
	public static final String ONE_HANDED = "jaymospowers:fiery_longsword_one_handed_";
	/**
	 * Every swing of our own sets, either grip: the ones with a smear and a roll of their own. The longsword's, and the
	 * greatsword's (2026-12-17, Andy's pick page: "on the shoulder while walking, held low across the body when standing").
	 */
	static final String[] SETS = {"jaymospowers:fiery_longsword_", "jaymospowers:fiery_greatblade_", "jaymospowers:fiery_blade_", "jaymospowers:fiery_pole_two_handed_",
		Claws.CLIPS};

	private Longswords() {
	}

	/** Whether {@code stack} is a longsword (any metal's, a bastard sword's, the Sunbrand's: the ones on {@code combo_longsword}). */
	public static boolean is(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("longsword") || path.contains("bastardsword") || path.equals("sunbrand");
	}

	/**
	 * The swing {@code holder} throws for {@code animation}: a longsword's two-handed swing turned into its one-handed one
	 * when it is held in one hand (the Grip switch), else {@code animation} as it is.
	 */
	public static String gripped(LivingEntity holder, String animation) {
		if (animation.startsWith(TWO_HANDED) && Grip.kind(holder) == Armed.Kind.ONE_HAND) {
			return ONE_HANDED + animation.substring(TWO_HANDED.length());
		}
		return animation;
	}

	/** Whether {@code animation} is one of our own sets' swings (either grip). */
	public static boolean ours(String animation) {
		for (String set : SETS) {
			if (animation.startsWith(set)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code stack} is a greatsword with our own set (a claymore, a zweihander: not a longsword). */
	public static boolean great(ItemStack stack) {
		return WeaponKind.of(stack) == WeaponKind.GREATSWORD && !is(stack);
	}

	/** Whether {@code stack} has a draw and an inspect of its own (combat.WeaponShow). */
	public static boolean shows(ItemStack stack) {
		WeaponKind kind = WeaponKind.of(stack);
		return is(stack) || great(stack) || KatanaForms.isKatana(stack) || kind != null && kind != WeaponKind.FIST && kind != WeaponKind.DAGGER
			&& kind != WeaponKind.CLAW && kind != WeaponKind.RAPIER || Claws.is(stack);
	}
}
