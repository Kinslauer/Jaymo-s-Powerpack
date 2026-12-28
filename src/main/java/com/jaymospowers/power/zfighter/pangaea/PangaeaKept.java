package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.ChunkPos;

/**
 * What came through whole when the lands joined (Andy's pick: bases and towns, on their own ground): chunks left just as they
 * were, and round them a ring of the Overworld's own country, made again as it was, that leans over {@link #RING} blocks from
 * the old ground to the joined land's.
 */
final class PangaeaKept {
	/** How wide the ring of its own country is (blocks), and how much its edge wanders. */
	static final double RING = 80.0;
	private static final double WANDER = 20.0;
	/** The piece's number that ring goes by: no piece of the plan's. */
	static final int CELL = Integer.MIN_VALUE;
	private static final int AROUND = (int) Math.ceil((RING + WANDER) / 16.0) + 1;

	private final LongSet chunks;

	PangaeaKept(LongSet chunks) {
		this.chunks = chunks;
	}

	LongSet chunks() {
		return this.chunks;
	}

	boolean has(long chunk) {
		return this.chunks.contains(chunk);
	}

	/** Whether this spot is in the country round something kept. */
	static boolean own(Spot spot) {
		return spot.cellX() == CELL;
	}

	/** The kept chunks near enough to this one to matter to it, only those with an edge towards something that isn't kept. */
	long[] near(ChunkPos pos) {
		LongArrayList out = new LongArrayList();
		for (int i = -AROUND; i <= AROUND; i++) {
			for (int j = -AROUND; j <= AROUND; j++) {
				int x = pos.x() + i, z = pos.z() + j;
				if (this.chunks.contains(ChunkPos.pack(x, z)) && !(this.chunks.contains(ChunkPos.pack(x + 1, z)) && this.chunks.contains(ChunkPos.pack(x - 1, z))
					&& this.chunks.contains(ChunkPos.pack(x, z + 1)) && this.chunks.contains(ChunkPos.pack(x, z - 1)))) {
					out.add(ChunkPos.pack(x, z));
				}
			}
		}
		return out.toLongArray();
	}

	/** What lies at (x, z), where {@code spot} would but for the {@code near} chunks that were kept. */
	static Spot at(long[] near, Spot spot, int x, int z) {
		double least = Double.MAX_VALUE;
		for (long chunk : near) {
			int x0 = ChunkPos.getX(chunk) << 4, z0 = ChunkPos.getZ(chunk) << 4;
			double dx = Math.max(0, Math.max(x0 - x, x - x0 - 15)), dz = Math.max(0, Math.max(z0 - z, z - z0 - 15));
			least = Math.min(least, dx * dx + dz * dz);
		}
		double out = RING + (PangaeaPlan.broad(101L, x / 37.0, z / 37.0) - 0.5) * 2.0 * WANDER * Math.min(1.0, least / 400.0) - Math.sqrt(least);
		return out > 0.0 ? new Spot(World.OVERWORLD, CELL, CELL, out, spot.shore())
			: new Spot(spot.world(), spot.cellX(), spot.cellZ(), Math.min(spot.seam(), -out), spot.shore());
	}

	/** {@code chunks} with everything within {@code more} chunks of them. */
	static LongOpenHashSet widened(LongSet chunks, int more) {
		LongOpenHashSet out = new LongOpenHashSet(chunks);
		for (long chunk : chunks) {
			for (int i = -more; i <= more; i++) {
				for (int j = -more; j <= more; j++) {
					if (i * i + j * j <= more * more + 1) {
						out.add(ChunkPos.pack(ChunkPos.getX(chunk) + i, ChunkPos.getZ(chunk) + j));
					}
				}
			}
		}
		return out;
	}
}
