package com.jaymoskitchen.pw.gear.arrow;

import net.minecraft.world.entity.Entity;

/** Stand-in for Powers' HeadFx in Kitchen's port: Vanilla+ has none of it. */
public final class HeadFx {
	private HeadFx() {}

	public static float againstArmour(Entity arrow, com.jaymoskitchen.pw.core.ArmourKind armour) { return 1.0F; }
}
