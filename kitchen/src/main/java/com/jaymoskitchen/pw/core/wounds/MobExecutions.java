package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Stand-in for Powers' MobExecutions in Kitchen's port: Vanilla+ has none of it. */
public final class MobExecutions {
	private MobExecutions() {}

	public static boolean busy(Mob mob) { return false; }
	public static void takeBroken(ServerLevel level, LivingEntity victim) {}
	public static boolean taunted(Mob mob, LivingEntity by) { return false; }
}
