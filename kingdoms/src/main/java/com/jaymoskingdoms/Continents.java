package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.RandomStateAccessor;
import com.jaymoskingdoms.seas.Offshore;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Which continent a place is on, read from the world's own continent noise without making a chunk. A continent is land
 * joined up over {@link #STEP}-block squares; its name is its first square (furthest north, then west), so every part of
 * it gives the same answer whichever chunk asks first, on any server with the same seed. Each continent is walked once
 * and kept.
 */
public final class Continents {
	/** The squares land is walked in (blocks). */
	static final int STEP = 256;
	/** Fewer squares than this (2 square km) is an island, not a continent. */
	static final int LEAST = 32;
	/** More than this (over 10,000 square km) is land without end, as in a flat or a one-biome world: no continents there. */
	static final int MOST = 160_000;
	/** A shore or an inland sea belongs to the continent within this many squares of it. */
	static final int SHORE = 5;
	/** The home continent is the nearest one within this many squares of the world's origin. */
	static final int HOME = 64;
	/** No continent: open sea, an island, or land without end. */
	public static final long NONE = Long.MIN_VALUE;

	/** The continent noise at a block. */
	@FunctionalInterface
	interface Noise {
		float at(int x, int z);
	}

	private static final Map<RandomState, Continents> WORLDS = Collections.synchronizedMap(new WeakHashMap<>());

	private final Noise noise;
	/** Every land square walked, to its continent ({@link #NONE}: an island's or endless land's). */
	private final Long2LongOpenHashMap known = new Long2LongOpenHashMap();
	private boolean homeKnown;
	private long home = NONE;

	Continents(Noise noise) {
		this.noise = noise;
	}

	static Continents of(RandomState state) {
		Continents c = WORLDS.get(state);
		if (c == null) {
			// (only the noise's own function and sampler are held, not the state: it is this map's weak key)
			var sampler = state.getSampler(((RandomStateAccessor)(Object)state).jaymoskingdoms$router().continents());
			c = new Continents((x, z) -> sampler.sampleValue(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED, x, 0, z));
			Continents first = WORLDS.putIfAbsent(state, c);
			c = first == null ? c : first;
		}
		return c;
	}

	/** The continent block (x, z) is on or just off, or {@link #NONE}. */
	synchronized long at(int x, int z) {
		return near(Math.floorDiv(x, STEP), Math.floorDiv(z, STEP), SHORE);
	}

	/** The home continent: the one nearest the world's origin. */
	synchronized long home() {
		if (!this.homeKnown) {
			this.home = near(0, 0, HOME);
			this.homeKnown = true;
		}
		return this.home;
	}

	/** The first continent met going out square ring by square ring from a square, always in the same order. */
	private long near(int cx, int cz, int reach) {
		for (int r = 0; r <= reach; r++) {
			for (int dz = -r; dz <= r; dz++) {
				for (int dx = -r; dx <= r; dx += Math.abs(dz) == r || r == 0 ? 1 : 2 * r) {
					long land = land(cx + dx, cz + dz);
					if (land != NONE) {
						return land;
					}
				}
			}
		}
		return NONE;
	}

	private boolean dry(int cx, int cz) {
		return this.noise.at(cx * STEP + STEP / 2, cz * STEP + STEP / 2) >= Offshore.SEA;
	}

	/** The continent a square is part of, walked out to its shores the first time it's asked for. */
	private long land(int cx, int cz) {
		long start = ChunkPos.pack(cx, cz);
		if (this.known.containsKey(start)) {
			return this.known.get(start);
		}
		if (!dry(cx, cz)) {
			return NONE;
		}
		LongOpenHashSet seen = new LongOpenHashSet(), sea = new LongOpenHashSet();
		LongArrayFIFOQueue open = new LongArrayFIFOQueue();
		seen.add(start);
		open.enqueue(start);
		int firstX = cx, firstZ = cz;
		boolean endless = false;
		while (!open.isEmpty() && !endless) {
			long at = open.dequeueLong();
			int x = ChunkPos.getX(at), z = ChunkPos.getZ(at);
			if (z < firstZ || z == firstZ && x < firstX) {
				firstX = x;
				firstZ = z;
			}
			for (int side = 0; side < 4; side++) {
				int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0), nz = z + (side == 2 ? 1 : side == 3 ? -1 : 0);
				long next = ChunkPos.pack(nx, nz);
				if (seen.contains(next) || sea.contains(next)) {
					continue;
				}
				// (joined to land walked before, which only stops short of its shores when it is endless)
				if (this.known.containsKey(next) || seen.size() >= MOST) {
					endless = true;
					break;
				}
				if (dry(nx, nz)) {
					seen.add(next);
					open.enqueue(next);
				} else {
					sea.add(next);
				}
			}
		}
		long name = endless || seen.size() < LEAST ? NONE : ChunkPos.pack(firstX, firstZ);
		for (long square : seen) {
			this.known.put(square, name);
		}
		return name;
	}
}
