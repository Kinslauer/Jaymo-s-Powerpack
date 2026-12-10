package com.jaymoskitchen.pw.power.zfighter;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' ZFighterGrab in Kitchen's port: Vanilla+ has none of it. */
public final class ZFighterGrab {
	private ZFighterGrab() {}

	public static boolean airCatch(ServerPlayer player, LivingEntity foe) { return false; }
	public static boolean grappleFury(ServerPlayer player, LivingEntity foe) { return false; }
	public static boolean grappleStrong(ServerPlayer player, LivingEntity foe) { return false; }
	public static void grappleThrow(ServerPlayer player, LivingEntity foe, float power) {}
	public static double grappleThrowScale(ServerPlayer player) { return 0.0; }
	public static boolean holding(Player player) { return false; }
}
