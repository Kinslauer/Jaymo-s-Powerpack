package com.jaymoskitchen.pw.power.arsenal;

import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' ArsenalVoid in Kitchen's port: Vanilla+ has none of it. */
public final class ArsenalVoid {
	private ArsenalVoid() {}

	public static boolean isVoid(@Nullable Entity entity) { return false; }
}
