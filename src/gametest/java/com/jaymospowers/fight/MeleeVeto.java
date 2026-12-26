package com.jaymospowers.fight;

import net.minecraft.world.entity.Mob;

/** Test-only: the one mob whose attacks are vetoed, and how often it was asked. */
public final class MeleeVeto {
	public static @org.jspecify.annotations.Nullable Mob held;
	public static int asked;

	private MeleeVeto() {
	}
}
