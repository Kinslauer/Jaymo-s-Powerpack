package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.Entity;

/** Stand-in for Powers' downed state: nobody is downed in Kitchen. */
public final class Downed {
	private Downed() {
	}

	public static boolean isDowned(Entity entity) {
		return false;
	}
}
