package com.jaymospowers.power.smoke;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Fires fill rooms with real smoke (Andy's pick, 2026-12-02, after Physics Mod's fire look; our own code): a fire or a lit
 * campfire under a roof feeds the same gas as the Smoke power ({@link SmokeField}, nobody's smoke), sooty and dark. The gas
 * does the rest: it pools under the ceiling, banks down toward the floor, leaks out of doors and windows and rides
 * Advanced Chimneys' chimneys up and out; it hides you and greys your view like Smoke's, and breathing it counts toward
 * Kingdoms' smoke sickness ({@link #fireDensity}).
 * <ul>
 * <li>Only under a roof: within {@link #ROOF_REACH} above, a block that stops smoke (or most of it, like a slab). Leaves are no roof (a forest fire keeps its
 * plumes), nor is open sky.</li>
 * <li>Only within {@link #NEAR} blocks of a player, and at most {@link #BUDGET} puffs a tick in all, so a big blaze can't
 * flood the gas.</li>
 * <li>A fire puffs on each of its own ticks (about every two seconds); a lit campfire every {@link #CAMPFIRE_EVERY}
 * ticks, much less.</li>
 * </ul>
 */
public final class SmokeFromFire {
	/** How much smoke a burning block puffs on each of its ticks, and a lit campfire on each of its turns. */
	static final float FIRE_SMOKE = 0.6F, CAMPFIRE_SMOKE = 0.25F;
	/** How sooty: black off a fire, dark grey off a campfire. */
	static final float FIRE_SOOT = 0.9F, CAMPFIRE_SOOT = 0.55F;
	static final int CAMPFIRE_EVERY = 40;
	static final int ROOF_REACH = 12;
	static final double NEAR = 48.0;
	static final int BUDGET = 8;

	private static int left = BUDGET;

	private SmokeFromFire() {
	}

	static void init() {
		ServerTickEvents.START_SERVER_TICK.register(server -> left = BUDGET);
	}

	/** From the fire block's tick (mixin). */
	public static void fire(ServerLevel level, BlockPos pos) {
		feed(level, pos, FIRE_SMOKE, FIRE_SOOT);
	}

	/** From a lit campfire's tick (mixin). */
	public static void campfire(ServerLevel level, BlockPos pos) {
		if ((level.getGameTime() + pos.asLong()) % CAMPFIRE_EVERY != 0) {
			return;
		}
		feed(level, pos, CAMPFIRE_SMOKE, CAMPFIRE_SOOT);
	}

	private static void feed(ServerLevel level, BlockPos pos, float amount, float soot) {
		if (left <= 0 || !level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, NEAR) || !roofed(level, pos)) {
			return;
		}
		left--;
		SmokeField.puffSooty(level, Vec3.atCenterOf(pos).add(0.0, 0.4, 0.0), amount, null, soot);
	}

	/** Whether a roof (not leaves, not open sky) stands over {@code pos}. */
	static boolean roofed(Level level, BlockPos pos) {
		BlockPos.MutableBlockPos cursor = pos.mutable();
		for (int up = 1; up <= ROOF_REACH; up++) {
			cursor.move(0, 1, 0);
			BlockState state = level.getBlockState(cursor);
			if (state.isAir() || state.is(BlockTags.FIRE)) {
				continue;
			}
			if (state.is(BlockTags.LEAVES)) {
				return false;
			}
			if (SmokeField.leak(level, cursor) < 0.5F) {
				return true;
			}
		}
		return false;
	}

	/** Whether there's any smoke at all in {@code level} (cheap). */
	public static boolean any(Level level) {
		return SmokeField.any(level);
	}

	/** How thick the fire smoke (nobody's) is in the block at {@code pos}: Kingdoms' smoke sickness breathes it. */
	public static float fireDensity(Level level, BlockPos pos) {
		return SmokeField.owner(level, pos) == 0 ? SmokeField.density(level, pos) : 0.0F;
	}
}
