package com.jaymoskitchen.pw.power.darktide;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Stand-in for Powers' DarktideLooks in Kitchen's port: Vanilla+ has none of it. */
public final class DarktideLooks {
	private DarktideLooks() {}

	public static final int PALE = 0xCFE8FF;
	public static void cut(ServerLevel level, Vec3 from, Vec3 at, double length, float width, int color) {}
	public static void ink(ServerLevel level, Vec3 at, int count, double spread) {}
}
