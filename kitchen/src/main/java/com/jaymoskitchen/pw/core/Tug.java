package com.jaymoskitchen.pw.core;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Pulls that go on for a while. A player's own game moves them, and the server's copy of their motion is old news, so a pull
 * on a player starts from how they last moved and is sent to them.
 */
public final class Tug {
	/** A player is tugged once in this many ticks, that many ticks' worth at a time: in between, their own steps and jumps count. */
	static final int EVERY = 4;
	static final double GROUND_KEEP = 0.546, AIR_KEEP = 0.91, WATER_KEEP = 0.8, FALL = 0.08, FALL_KEEP = 0.98;

	private Tug() {
	}

	/** Draws {@code who} along by {@code by} a tick; call it every tick of the pull. */
	public static void draw(Entity who, Vec3 by) {
		if (who instanceof ServerPlayer player) {
			if (player.tickCount % EVERY == 0) {
				player.setDeltaMovement(motion(player).add(by.scale(EVERY)));
				player.needsSync = true;
				player.syncVelocity = true;
			}
			return;
		}
		who.push(by);
		who.needsSync = true;
	}

	/** How {@code player} would go on moving by themselves: their last step, with the drag and fall their own game puts on it. */
	public static Vec3 motion(ServerPlayer player) {
		Vec3 v = player.getKnownMovement();
		if (player.isInWater() || player.isInLava()) {
			return v.scale(WATER_KEEP);
		}
		return player.onGround() ? new Vec3(v.x * GROUND_KEEP, 0.0, v.z * GROUND_KEEP)
			: new Vec3(v.x * AIR_KEEP, (v.y - FALL) * FALL_KEEP, v.z * AIR_KEEP);
	}
}
