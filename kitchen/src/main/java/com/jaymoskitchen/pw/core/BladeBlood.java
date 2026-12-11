package com.jaymoskitchen.pw.core;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' BladeBlood in Kitchen's port: Vanilla+ has none of it. */
public final class BladeBlood {
	private BladeBlood() {}

	public static boolean bleeds(LivingEntity target) { return false; }

	/** A finisher's blade blow (Finishers): no blood in Kitchen until the gore port lands. */
	public static void splash(LivingEntity target, float amount) {}

	/** A finisher's blunt blow (Finishers): none yet. */
	public static void blunt(LivingEntity target, float amount) {}

	/** A finisher's crushing last blow (Finishers): none yet. */
	public static void crushed(LivingEntity target) {}
}
