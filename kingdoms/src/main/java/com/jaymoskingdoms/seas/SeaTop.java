package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Stacked;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * The sea's level beside a boat, read from the water. In a One Dimension world the level's own sea level is the top
 * band's (the Cloud Sea's), and the Overworld band's settings don't match where the water lies either (Jaymo's Powers'
 * tides found the same), so a boat's deck searched from it was never found and she got no helm. An ordinary world
 * keeps the level's own answer.
 */
public final class SeaTop {
	/** How far outside the boat's box the water is looked at, the gap between columns, and how many must agree. */
	static final int OUT = 3, STEP = 2, AGREE = 3;
	/** How far above and below the box the top of the water is looked for. */
	static final int REACH = 12;

	private SeaTop() {
	}

	/** The sea's level (the first height above its top block) round {@code box}; the level's own if none can be read. */
	public static int at(ServerLevel level, BoundingBox box) {
		if (Stacked.overworldBand(level) == null) {
			return level.getSeaLevel();
		}
		Map<Integer, Integer> votes = new HashMap<>();
		int x0 = box.minX() - OUT, x1 = box.maxX() + OUT, z0 = box.minZ() - OUT, z1 = box.maxZ() + OUT;
		for (int x = x0; x <= x1; x += STEP) {
			vote(level, x, z0, box, votes);
			vote(level, x, z1, box, votes);
		}
		for (int z = z0 + STEP; z < z1; z += STEP) {
			vote(level, x0, z, box, votes);
			vote(level, x1, z, box, votes);
		}
		int best = Integer.MIN_VALUE, most = 0;
		for (Map.Entry<Integer, Integer> e : votes.entrySet()) {
			if (e.getValue() > most) {
				best = e.getKey();
				most = e.getValue();
			}
		}
		return most >= AGREE ? best : level.getSeaLevel();
	}

	/** The top of the water in this column, within reach of the box, voted for (none if the chunk isn't loaded). */
	private static void vote(ServerLevel level, int x, int z, BoundingBox box, Map<Integer, Integer> votes) {
		if (!Loaded.made(level, x, z)) {
			return;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, box.maxY() + REACH, z);
		for (int y = box.maxY() + REACH; y >= box.minY() - REACH; y--) {
			at.setY(y);
			FluidState here = level.getFluidState(at);
			if (here.is(Fluids.WATER) && here.isSource()) {
				at.setY(y + 1);
				if (!level.getFluidState(at).is(Fluids.WATER)) {
					votes.merge(y + 1, 1, Integer::sum);
				}
				return;
			}
		}
	}
}
