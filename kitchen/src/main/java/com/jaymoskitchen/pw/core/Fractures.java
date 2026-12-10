package com.jaymoskitchen.pw.core;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Powers' Fractures as the combat sees it, in Kitchen's port: no bones break here; only what counts as a blunt weapon. */
public final class Fractures {
	private static final String[] BLUNT_WORDS = {"mace", "hammer", "club", "maul", "flail", "morning_star", "morningstar", "cudgel",
		"staff", "mallet", "sledge", "bludgeon", "knobkerrie", "truncheon", "baton"};

	private Fractures() {}

	/** A crushing weapon by its name (a cudgel or maul even in the swords tag; a flanged mace's flanges still cut). */
	static boolean crushingName(String path) {
		return (path.contains("cudgel") || path.contains("maul") || path.contains("bec_de_corbin")) && !path.contains("flanged");
	}

	public static boolean blunt(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (stack.is(Items.MACE) || crushingName(path)) {
			return true;
		}
		if (Dismember.blade(stack)) {
			return false;
		}
		for (String word : BLUNT_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}
}
