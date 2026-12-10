package com.jaymoskitchen.pw.power.arsenal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Stand-in for Powers' ArsenalBlinks in Kitchen's port: Vanilla+ has none of it. */
public final class ArsenalBlinks {
	private ArsenalBlinks() {}

	public static void rifts(ServerLevel level, LivingEntity e, Vec3 from, Vec3 to, boolean voidRift) {}
}
