package com.jaymospowers.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.locks.StampedLock;
import java.util.function.Supplier;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The carver biome of each chunk, kept for a generator and random state ({@code mixin/customchunks/CarverBiomeCacheMixin}):
 * what vanilla keeps on the chunk itself when the world-gen region is known. Each pair (one per layer of a stacked
 * world) has a fixed-size table, one slot per chunk position by hash, so memory stays bounded (about 16,000 chunks a
 * pair, the newest kept). The tables are dropped with their generator or random state (weak keys), so a world closing
 * frees them. Safe from C2ME's worker threads.
 */
public final class CarverBiomes {
	private static final int SIZE = 1 << 14;
	private static final Map<ChunkGenerator, Map<RandomState, Table>> TABLES = Collections.synchronizedMap(new WeakHashMap<>());

	private CarverBiomes() {
	}

	public static BiomeGenerationSettings get(ChunkGenerator generator, RandomState state, ChunkPos pos,
			Supplier<BiomeGenerationSettings> work) {
		if (state == null) {
			return work.get();
		}
		Table table;
		synchronized (TABLES) {
			table = TABLES.computeIfAbsent(generator, g -> new WeakHashMap<>()).computeIfAbsent(state, s -> new Table());
		}
		long key = pos.pack();
		BiomeGenerationSettings kept = table.get(key);
		if (kept != null) {
			return kept;
		}
		BiomeGenerationSettings made = work.get();
		if (made != null) {
			table.set(key, made);
		}
		return made;
	}

	private static final class Table {
		private final StampedLock lock = new StampedLock();
		private final long[] keys = new long[SIZE];
		private final BiomeGenerationSettings[] values = new BiomeGenerationSettings[SIZE];

		Table() {
			Arrays.fill(this.keys, Long.MIN_VALUE);
		}

		BiomeGenerationSettings get(long key) {
			int index = (int) HashCommon.mix(key) & (SIZE - 1);
			long stamp = this.lock.readLock();
			try {
				return this.keys[index] == key ? this.values[index] : null;
			} finally {
				this.lock.unlockRead(stamp);
			}
		}

		void set(long key, BiomeGenerationSettings value) {
			int index = (int) HashCommon.mix(key) & (SIZE - 1);
			long stamp = this.lock.writeLock();
			try {
				this.keys[index] = key;
				this.values[index] = value;
			} finally {
				this.lock.unlockWrite(stamp);
			}
		}
	}
}
