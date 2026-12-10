package com.jaymoskitchen.pw.power.darktide;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' DarktidePower in Kitchen's port: Vanilla+ has none of it. */
public final class DarktidePower implements com.jaymoskitchen.pw.api.Power {
	private DarktidePower() {}

	public static final DarktidePower INSTANCE = null;
	public static boolean has(Player player) { return false; }
	public static boolean spendFlowQuietly(ServerPlayer player, float amount) { return false; }
	public static void stir(ServerPlayer player) {}

	@Override
	public int color() {
		return 0;
	}
}
