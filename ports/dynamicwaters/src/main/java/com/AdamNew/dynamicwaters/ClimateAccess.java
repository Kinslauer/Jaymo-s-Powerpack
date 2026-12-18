package com.AdamNew.dynamicwaters;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * Jaymo's Powers 26.3 port: 1.21.1's {@code RandomState#sampler()} (one shared climate sampler) and
 * {@code BiomeSource#getNoiseBiome(x, y, z, sampler)} are gone. 26.3 builds a climate sampler for a sampler context and
 * picks biomes through a {@code BiomeResolver}. This keeps one uncached sampler per random state, as 1.21.1 did.
 *
 * <p>Biomes asked for with that sampler are kept, one slot per 4x4 column and height by hash, for the biome source and
 * sampler in use (Jaymo's Powers, 2026-12-18). Building watershed tiles asks the same river-mouth and ocean columns again
 * and again (neighbouring tiles and their seams share them): on the Deck that was 177 CPU seconds of a 2,209-chunk
 * pregen, each a fresh climate sample. An answer is a pure function of the source, sampler and position, so keeping it
 * changes nothing in the world. The river biomes the biome source paints in ({@code MultiNoiseBiomeSourceMixin}) are
 * skipped while this thread is generating rivers and before the world's generator is known, so answers are kept apart
 * by that flag and dropped when the generator changes. Lookups with any other sampler aren't kept.
 */
public final class ClimateAccess {
    private record Cached(RandomState state, Climate.Sampler sampler) {
    }

    /**
     * Samplers for the last few random states, newest first (a stacked world has one per layer, so a single slot made a
     * new sampler every time the layer changed).
     */
    private static volatile Cached[] cached = new Cached[0];
    private static final int CACHED_STATES = 4;

    /**
     * The kept biomes, for one biome source, one of {@link #sampler}'s samplers and the world's generator then: one table
     * for answers given while generating rivers, one for the rest.
     */
    private record Kept(BiomeSource source, Climate.Sampler sampler, Object generator, BiomeTable rivers, BiomeTable rest) {
    }

    /** At most {@link #KEPT_SOURCES} source-and-sampler tables, newest first (copied on change, read without a lock). */
    private static volatile Kept[] kept = new Kept[0];
    private static final int KEPT_SOURCES = 8;

    private ClimateAccess() {
    }

    public static Climate.Sampler sampler(RandomState randomState) {
        for (Cached c : cached) {
            if (c.state() == randomState) {
                return c.sampler();
            }
        }
        synchronized (ClimateAccess.class) {
            final Cached[] now = cached;
            for (Cached c : now) {
                if (c.state() == randomState) {
                    return c.sampler();
                }
            }
            final Cached made = new Cached(randomState, randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED));
            final Cached[] next = new Cached[Math.min(now.length + 1, CACHED_STATES)];
            next[0] = made;
            System.arraycopy(now, 0, next, 1, next.length - 1);
            cached = next;
            return made.sampler();
        }
    }

    private static boolean ours(Climate.Sampler sampler) {
        for (Cached c : cached) {
            if (c.sampler() == sampler) {
                return true;
            }
        }
        return false;
    }

    public static Holder<Biome> biome(BiomeSource source, int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        if (!ours(sampler)) {
            return source.createResolver(sampler).getNoiseBiome(quartX, quartY, quartZ);
        }
        final Object generator = HydrologyManager.getGlobalGenerator();
        final Kept k = kept(source, sampler, generator);
        final BiomeTable table = HydrologyManager.isGeneratingRivers() ? k.rivers() : k.rest();
        final Holder<Biome> known = table.get(quartX, quartY, quartZ);
        if (known != null) {
            return known;
        }
        final Holder<Biome> biome = source.createResolver(sampler).getNoiseBiome(quartX, quartY, quartZ);
        table.set(quartX, quartY, quartZ, biome);
        return biome;
    }

    private static Kept kept(BiomeSource source, Climate.Sampler sampler, Object generator) {
        for (Kept k : kept) {
            if (k.source() == source && k.sampler() == sampler && k.generator() == generator) {
                return k;
            }
        }
        synchronized (ClimateAccess.class) {
            final Kept[] now = kept;
            for (Kept k : now) {
                if (k.source() == source && k.sampler() == sampler && k.generator() == generator) {
                    return k;
                }
            }
            final Kept made = new Kept(source, sampler, generator, new BiomeTable(), new BiomeTable());
            final java.util.List<Kept> next = new java.util.ArrayList<>();
            next.add(made);
            for (Kept k : now) {
                // tables for another generator belong to a world that's gone; past the limit the oldest go
                if (next.size() < KEPT_SOURCES && k.generator() == generator && ours(k.sampler())) {
                    next.add(k);
                }
            }
            kept = next.toArray(new Kept[0]);
            return made;
        }
    }

    /** A fixed-size table of biomes by quart position, one slot per position by hash; the newest answer wins a slot. */
    private static final class BiomeTable {
        private static final int SIZE = 1 << 16;
        private final java.util.concurrent.locks.StampedLock lock = new java.util.concurrent.locks.StampedLock();
        private final long[] keys = new long[SIZE];
        private final int[] heights = new int[SIZE];
        @SuppressWarnings("unchecked")
        private final Holder<Biome>[] values = (Holder<Biome>[]) new Holder[SIZE];

        BiomeTable() {
            java.util.Arrays.fill(this.keys, Long.MIN_VALUE);
        }

        private static long key(int quartX, int quartZ) {
            return ((long) quartX << 32) | (quartZ & 0xFFFFFFFFL);
        }

        private static int index(long key, int quartY) {
            return (int) it.unimi.dsi.fastutil.HashCommon.mix(key * 31 + quartY) & (SIZE - 1);
        }

        Holder<Biome> get(int quartX, int quartY, int quartZ) {
            final long key = key(quartX, quartZ);
            final int index = index(key, quartY);
            final long stamp = this.lock.readLock();
            try {
                return this.keys[index] == key && this.heights[index] == quartY ? this.values[index] : null;
            } finally {
                this.lock.unlockRead(stamp);
            }
        }

        void set(int quartX, int quartY, int quartZ, Holder<Biome> biome) {
            final long key = key(quartX, quartZ);
            final int index = index(key, quartY);
            final long stamp = this.lock.writeLock();
            try {
                this.keys[index] = key;
                this.heights[index] = quartY;
                this.values[index] = biome;
            } finally {
                this.lock.unlockWrite(stamp);
            }
        }
    }
}
