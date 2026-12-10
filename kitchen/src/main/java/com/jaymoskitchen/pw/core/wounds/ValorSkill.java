package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.damagesource.DamageSource;

/** Stand-in for Powers' ValorSkill in Kitchen's port: Vanilla+ has none of it. */
public final class ValorSkill {
	private ValorSkill() {}

	public static boolean pierces(DamageSource source) { return false; }
}
