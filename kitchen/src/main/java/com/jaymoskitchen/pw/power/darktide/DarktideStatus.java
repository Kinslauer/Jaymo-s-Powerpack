package com.jaymoskitchen.pw.power.darktide;

import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' DarktideStatus in Kitchen's port: Vanilla+ has none of it. */
public final class DarktideStatus {
	private DarktideStatus() {}

	public static void stun(LivingEntity target, int ticks) {}
	public static boolean stunned(LivingEntity entity) { return false; }
}
