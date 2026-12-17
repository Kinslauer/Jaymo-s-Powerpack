package com.jaymoskingdoms.gritshell;

import net.minecraft.world.item.ItemStack;

/** How cracked a gritshell's shell is (on the beast and on the worn Shell), by what's left of it: the mod's four stages. */
public enum ShellCrack {
	NONE("none", 1.0F), SMALL("small", 0.8F), MEDIUM("medium", 0.5F), LARGE("large", 0.2F);

	public final String key;
	final float from;

	ShellCrack(String key, float from) {
		this.key = key;
		this.from = from;
	}

	/** The stage of a shell with {@code left} of {@code max} points (the highest stage whose share it is at or over). */
	public static ShellCrack of(int left, int max) {
		float share = max <= 0 ? 0.0F : (float) left / max;
		for (ShellCrack crack : values()) {
			if (share >= crack.from) {
				return crack;
			}
		}
		return LARGE;
	}

	/** The worn Shell's stage, by its wear. */
	public static ShellCrack of(ItemStack stack) {
		if (!stack.isDamageableItem()) {
			return NONE;
		}
		return of(stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage());
	}
}
