package com.jaymoskitchen.pw.power.chrono;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Stand-in for Powers' ChronoFlow in Kitchen's port: Vanilla+ has none of it. */
public final class ChronoFlow {
	private ChronoFlow() {}

	public static void coming(ServerPlayer target, LivingEntity attacker, int ticks, boolean red) {}
	public static boolean flung(LivingEntity entity) { return false; }
	public static void keepCombo(ServerPlayer player) {}
	public static boolean on(net.minecraft.world.entity.player.Player player) { return false; }
	public static boolean stunned(LivingEntity entity) { return false; }
}
