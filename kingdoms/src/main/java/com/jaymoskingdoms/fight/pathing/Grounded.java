package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Telling the town's ground from a building's roof (Dege, 2026-12-13: "too often i see groups on the roof of a building when
 * they could be filling the entire city's various interiors"). Two things sent townsfolk up there: a house's chimney is
 * topped with a lit campfire ({@link Buildings}), and the evening's fires and dances ({@link Routines}) and the town's
 * campfire gatherings ({@link TownFiresides}) took any lit campfire for the town's fire; and a stroll aimed at the top block
 * of wherever it fell, which on a building is its roof.
 * <p>
 * A floor is ground when it and the {@link #UNDER} blocks beneath it are all solid (or water): a roof or an upper storey has
 * a room under it. A fire is a gathering fire only when at least {@link #RING} of the eight places round it are ground one can
 * stand on, level with it or a step up (a fire pit sunk into paving); a chimney top has air round it, a fire on a flat roof
 * has the room under the roof.
 */
public final class Grounded {
	/** Solid blocks under a floor for it to count as ground. */
	static final int UNDER = 3;
	/** Places round a fire one must be able to stand on for it to be a gathering fire. */
	static final int RING = 3;
	/** How far down from the top a stroll's or a stand's ground is looked for. */
	static final int DOWN = 16;

	private Grounded() {
	}

	/**
	 * Whether {@code floor} (a block stood on, solid) and the blocks under it are solid (or water: a pond's bed, a dock over a
	 * river) all the way down {@link #UNDER}.
	 */
	public static boolean solidUnder(ServerLevel level, BlockPos floor) {
		if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
			return false;
		}
		for (int dy = 1; dy <= UNDER; dy++) {
			BlockPos p = floor.below(dy);
			if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Whether one could stand at {@code feet} on ground: room for a body there, and ground under it. */
	public static boolean standsOnGround(ServerLevel level, BlockPos feet) {
		return open(level, feet) && open(level, feet.above()) && level.getFluidState(feet).isEmpty() && solidUnder(level, feet.below());
	}

	/** Whether the fire at {@code fire} stands on the town's ground (not a chimney top or a roof). */
	public static boolean groundFire(ServerLevel level, BlockPos fire) {
		int ring = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos side = fire.offset(dx, 0, dz);
				if (!Loaded.made(level, side)) {
					continue;
				}
				if (standsOnGround(level, side) || standsOnGround(level, side.above())) {
					ring++;
				}
			}
		}
		return ring >= RING;
	}

	/**
	 * The top of column {@code at} if it's ground, else the first place one can stand on ground going down from it (a street
	 * under eaves, a house's ground floor under its roof); null if there's none within {@link #DOWN}.
	 */
	static @Nullable BlockPos groundAt(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX(), at.getZ())) {
			return null;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		for (int dy = 0; dy <= DOWN; dy++) {
			BlockPos feet = top.below(dy);
			if (standsOnGround(level, feet)) {
				return feet;
			}
		}
		return null;
	}

	/** The top of column {@code at} when it's open ground under the sky (a street, a green), else null (a roof, water). */
	public static @Nullable BlockPos skyGround(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX(), at.getZ())) {
			return null;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		return standsOnGround(level, top) ? top : null;
	}

	private static boolean open(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
	}
}
