package com.jaymoskitchen.pw.core.wet;

import net.minecraft.world.entity.Entity;

/** Stand-in for Powers' wetness, in Kitchen's port: Vanilla+ keeps no wetness, so a body is soaked only while in water. */
public final class Wet {
	private Wet() {
	}

	public static boolean soaked(Entity body) {
		return body.isInWater();
	}
}
