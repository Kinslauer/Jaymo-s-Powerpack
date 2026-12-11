package com.jaymospowers.water;

import com.jaymospowers.core.Solar;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The tidal stream ({@code docs/Solar-Day-Plan.md} T4; Andy: tide effects for everyone, boat currents): in the sea near a
 * coast, the still water runs along the shore, one way on the flood and the other on the ebb, strongest mid-tide and
 * nothing at slack water ({@link Solar#tideFlow}). Small, and only within {@link #COAST_RANGE} of land, fading out to sea.
 * {@link Currents#carry} adds it where the water has no flow of its own, on both sides.
 */
public final class TideStream {
	/** The push along the shore at the middle of a spring tide's flood or ebb, against a river's ({@link Currents#CURRENT}). */
	static final double STRENGTH = 0.5;
	/** How far out from land the stream runs (blocks), looked for along this many ways round, and how far apart it is kept (blocks: a square's side). */
	static final int COAST_RANGE = 16, WAYS = 8, SQUARE_SHIFT = 2;
	/** The shores worked out, by side, world and square; dropped when there are this many. */
	static final int KEPT_MOST = 8192;

	/** The way along the shore (unit, flat) and how near the land is (1 at the water's edge, 0 at {@link #COAST_RANGE} out), or none. */
	private record Shore(Vec3 along, double near) {
	}

	private static final Shore NONE = new Shore(Vec3.ZERO, 0.0);
	private static final Map<String, Shore> SHORES = new ConcurrentHashMap<>();

	private TideStream() {
	}

	/** The tidal stream at {@code pos} now, as a share of {@link Currents#CURRENT} along the way it runs (zero where there's none). */
	static Vec3 at(Level level, BlockPos pos) {
		if (!Solar.turns(level)) {
			return Vec3.ZERO;
		}
		int turning = Solar.flooding(level) ? 1 : Solar.ebbing(level) ? -1 : 0;
		if (turning == 0) {
			return Vec3.ZERO;
		}
		Shore shore = shore(level, pos);
		if (shore.near() <= 0.0) {
			return Vec3.ZERO;
		}
		return shore.along().scale(turning * STRENGTH * shore.near() * Math.min(1.2, Solar.tideFlow(level)));
	}

	private static Shore shore(Level level, BlockPos pos) {
		String key = (level.isClientSide() ? "c" : "s") + level.dimension().identifier() + "/" + (pos.getX() >> SQUARE_SHIFT) + "," + (pos.getZ() >> SQUARE_SHIFT);
		Shore known = SHORES.get(key);
		if (known != null) {
			return known;
		}
		if (SHORES.size() > KEPT_MOST) {
			SHORES.clear();
		}
		Shore shore = find(level, pos);
		SHORES.put(key, shore);
		return shore;
	}

	/** The nearest land round {@code pos} in the sea, out along {@link #WAYS} ways: the shore runs square to the way it lies. */
	private static Shore find(Level level, BlockPos pos) {
		var biome = level.getBiome(pos);
		if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN) && !biome.is(BiomeTags.IS_BEACH)) {
			return NONE;
		}
		int sea = com.jaymospowers.compat.Stacked.seaLevel(level) - 1;
		double nearest = COAST_RANGE + 1;
		Vec3 land = Vec3.ZERO;
		for (int way = 0; way < WAYS; way++) {
			double angle = Math.PI * 2.0 * way / WAYS;
			double dx = Math.cos(angle), dz = Math.sin(angle);
			for (int step = 1; step <= COAST_RANGE && step < nearest; step++) {
				int x = pos.getX() + (int) Math.round(dx * step), z = pos.getZ() + (int) Math.round(dz * step);
				// (on a server, only a chunk loaded now: a wanted one still being made would hold the server thread till it's done)
				if (level instanceof net.minecraft.server.level.ServerLevel server ? !SeaTides.loaded(server, x >> 4, z >> 4) : !level.hasChunk(x >> 4, z >> 4)) {
					break;
				}
				BlockPos top = new BlockPos(x, sea, z);
				if (!level.getFluidState(top).is(FluidTags.WATER) && level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) > sea) {
					nearest = step;
					land = new Vec3(dx, 0.0, dz);
					break;
				}
			}
		}
		if (nearest > COAST_RANGE) {
			return NONE;
		}
		// along the shore: the land on the left going with the flood
		return new Shore(new Vec3(-land.z, 0.0, land.x), 1.0 - (nearest - 1) / COAST_RANGE);
	}
}
