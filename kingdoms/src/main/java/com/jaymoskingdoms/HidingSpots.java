package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Somewhere to hide by a road: a dry spot off the path with bushes, trunks, bamboo, rocks or a wall about it, for those
 * who lie in wait ({@link ClanPatrols}). A few columns round the road are looked at, only in land already made and loaded.
 */
final class HidingSpots {
	/** Columns looked at for one hider, and how far above or below the road a spot may be (blocks). */
	static final int TRIES = 48, STEP = 5;
	/** Two hiders keep this far apart (blocks). */
	static final double APART = 2.0;
	/** What standing in tall growth is worth against each thing beside the spot, at the feet or the head. */
	static final int IN_GROWTH = 2;

	private HidingSpots() {
	}

	/** The best covered spot between {@code near} and {@code far} blocks of {@code road}, none of {@code taken}; null if there's none at all. */
	static @Nullable BlockPos find(ServerLevel level, BlockPos road, int near, int far, List<BlockPos> taken, RandomSource random) {
		BlockPos best = null;
		int most = 0;
		for (int i = 0; i < TRIES; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = near + random.nextDouble() * (far - near);
			BlockPos column = BlockPos.containing(road.getX() + 0.5 + Math.cos(a) * r, road.getY(), road.getZ() + 0.5 + Math.sin(a) * r);
			if (!Loaded.made(level, column.offset(-1, 0, -1), column.offset(1, 0, 1))) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(at.getY() - road.getY()) > STEP) {
				continue;
			}
			boolean crowded = false;
			for (BlockPos t : taken) {
				crowded |= t.distSqr(at) < APART * APART;
			}
			int worth = crowded ? 0 : worth(level, at);
			if (worth > most) {
				most = worth;
				best = at.immutable();
			}
		}
		return best;
	}

	/** How well hidden one standing at {@code at} is: nothing if they can't stand there or it is the open or the path. */
	static int worth(ServerLevel level, BlockPos at) {
		BlockState under = level.getBlockState(at.below());
		if (!open(level, at) || !open(level, at.above()) || under.getCollisionShape(level, at.below()).isEmpty() || under.is(Blocks.DIRT_PATH)) {
			return 0;
		}
		int n = level.getBlockState(at).isAir() ? 0 : IN_GROWTH;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos side = at.relative(d);
			for (BlockPos p : new BlockPos[] {side, side.above()}) {
				BlockState s = level.getBlockState(p);
				if (!s.isAir() && s.getFluidState().isEmpty()) {
					n++;
				}
			}
		}
		// (boxed in on every side, nobody could come out)
		boolean out = false;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			out |= open(level, at.relative(d)) && open(level, at.relative(d).above());
		}
		return out ? n : 0;
	}

	private static boolean open(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
	}
}
