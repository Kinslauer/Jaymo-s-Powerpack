package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.core.wounds.Downed;
import net.minecraft.world.entity.Entity;

/**
 * Someone nobody should walk up to just now: down (in Kitchen, lying limp in its ragdoll) or carried. Kitchen's port of
 * Powers' check, which also covers its own wound states (fainting, waking somewhere, Chrono's held death); Kitchen has none.
 */
public final class OutOfPlay {
	private OutOfPlay() {
	}

	public static boolean is(Entity entity) {
		return Downed.isDowned(entity) || Carry.isCarried(entity);
	}
}
