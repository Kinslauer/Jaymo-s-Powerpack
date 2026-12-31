package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import com.AdamNew.dynamicwaters.terrain.WatershedStats;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

public final class LakeHollows {
    public enum Kind {
        NONE,

        FLOODED,

        OPEN
    }

    public static final int LAKE_HOLLOW_COLUMNS = 128;

    public static final int LAKE_HOLLOW_REACH = 3;

    public static final int LAKE_HOLD_DEPTH = 8;

    private static final int[] DX4 = { 1, -1, 0, 0 };
    private static final int[] DZ4 = { 0, 0, 1, -1 };

    private static final int MEMO_LIMIT = 1 << 16;

    private LakeHollows() {
    }

    private static final class Ground {
        int startX, startZ;
        int[] heights;
        long generation = -1;
        final Long2IntOpenHashMap sampled = new Long2IntOpenHashMap();
        final Long2ObjectOpenHashMap<Verdict> verdicts = new Long2ObjectOpenHashMap<>();
    }

    private record Verdict(WatershedLake lake, Kind kind) {
    }

    private static final ThreadLocal<Ground> GROUND = ThreadLocal.withInitial(Ground::new);

    public static void setChunkGround(int startX, int startZ, int[] heights) {
        final Ground g = GROUND.get();
        g.startX = startX;
        g.startZ = startZ;
        g.heights = heights;
    }

    public static void clearChunkGround() {
        GROUND.get().heights = null;
    }

    private static Ground ground() {
        final Ground g = GROUND.get();
        final long generation = HydrologyManager.regionGeneration();
        if (g.generation != generation) {
            g.sampled.clear();
            g.verdicts.clear();
            g.generation = generation;
        }
        return g;
    }

    private static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    static int groundAt(int x, int z, ChunkGenerator generator, RandomState randomState) {
        final Ground g = ground();
        final int[] hs = g.heights;
        if (hs != null) {
            final int lx = x - g.startX, lz = z - g.startZ;
            if (lx >= 0 && lz >= 0 && lx < 16 && lz < 16) return hs[lx + lz * 16];
        }
        final long key = pack(x, z);
        int v = g.sampled.getOrDefault(key, Integer.MIN_VALUE);
        if (v == Integer.MIN_VALUE) {
            v = CoarseHeightField.trueSurfaceAt(x, z, generator, randomState) - 1;
            if (g.sampled.size() >= MEMO_LIMIT) g.sampled.clear();
            g.sampled.put(key, v);
        }
        return v;
    }

    static Kind kind(WatershedLake lake, int x, int z, int ground, int lipDepth,
            ChunkGenerator generator, RandomState randomState) {
        final Ground g = ground();
        final long start = pack(x, z);
        final Verdict known = g.verdicts.get(start);
        if (known != null && known.lake() == lake) return known.kind();

        final int waterY = lake.waterY;
        final LongArrayList members = new LongArrayList();
        final LongOpenHashSet seen = new LongOpenHashSet();
        members.add(start);
        seen.add(start);
        boolean touches = false, open = !lake.near(x, z, LAKE_HOLLOW_REACH);
        boolean beyondLip = ground < waterY - lipDepth || !lake.covers(x, z);
        for (int k = 0; k < members.size() && !open; k++) {
            final long m = members.getLong(k);
            final int mx = (int) (m >> 32), mz = (int) m;
            for (int d = 0; d < 4; d++) {
                final int nx = mx + DX4[d], nz = mz + DZ4[d];
                final long nk = pack(nx, nz);
                if (!seen.add(nk)) continue;
                final int gn = groundAt(nx, nz, generator, randomState);
                if (gn >= waterY) continue;
                if (HydrologyManager.lakeWaterAt(lake, nx, nz, gn, generator, randomState)) {
                    touches = true;
                    continue;
                }
                if (members.size() >= LAKE_HOLLOW_COLUMNS || !lake.near(nx, nz, LAKE_HOLLOW_REACH)) {
                    open = true;
                    break;
                }
                if (gn < waterY - lipDepth || !lake.covers(nx, nz)) beyondLip = true;
                members.add(nk);
            }
        }
        final Kind kind = open ? Kind.OPEN : touches && beyondLip ? Kind.FLOODED : Kind.NONE;
        if (g.verdicts.size() + members.size() > MEMO_LIMIT) g.verdicts.clear();
        final Verdict verdict = new Verdict(lake, kind);
        for (int k = 0; k < members.size(); k++) g.verdicts.put(members.getLong(k), verdict);
        return kind;
    }

    static boolean besideWater(WatershedLake lake, int x, int z, ChunkGenerator generator, RandomState randomState) {
        for (int d = 0; d < 4; d++) {
            final int nx = x + DX4[d], nz = z + DZ4[d];
            final int gn = groundAt(nx, nz, generator, randomState);
            if (gn < lake.waterY && HydrologyManager.lakeWaterAt(lake, nx, nz, gn, generator, randomState)) return true;
        }
        return false;
    }

    /**
     * Jaymo's Powers 26.3 port. How far out (blocks) a lake's berm may reach, falling a block for each block out. A lake
     * whose surface stands more than its lip (or {@link #LAKE_HOLD_DEPTH}) over the ground beside it got no bank at all,
     * so on a chunk edge its water stood as a sheer wall over the lower land (Andy's clip, 2026-12-09: a lake at y 82
     * beside a valley at y 73).
     */
    public static final int LAKE_BERM_REACH = 16;

    /**
     * The top of the berm that holds {@code lake} at the column {@code (x, z)}, whose ground is {@code ground}: the lake's
     * water level beside its water, a block lower for each block further out, so the bank slopes down to the land instead
     * of the water standing as a wall. {@code Integer.MIN_VALUE} where no lake water is near enough to need one.
     * <p>
     * Lake water is judged by {@link HydrologyManager#lakeWaterAt} on {@link #groundAt}, the same test {@link #besideWater}
     * makes, so the chunk on either side of a lake's edge works out the same water and the same berm.
     */
    static int bermTop(WatershedLake lake, int x, int z, int ground, ChunkGenerator generator, RandomState randomState) {
        final int drop = lake.waterY - ground;
        if (drop <= 0 || generator == null || randomState == null) return Integer.MIN_VALUE;
        final int reach = Math.min(LAKE_BERM_REACH, drop);
        if (!lake.near(x, z, (reach >> CoarseHeightField.CELL_SHIFT) + 2)) return Integer.MIN_VALUE;
        int best = Integer.MAX_VALUE;
        for (int r = 1; r <= reach; r++) {
            if (r * r >= best) break;
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    final int d2 = dx * dx + dz * dz;
                    if (d2 >= best || d2 > reach * reach) continue;
                    final int nx = x + dx, nz = z + dz;
                    final int gn = groundAt(nx, nz, generator, randomState);
                    if (gn < lake.waterY && HydrologyManager.lakeWaterAt(lake, nx, nz, gn, generator, randomState)) best = d2;
                }
            }
        }
        if (best == Integer.MAX_VALUE) return Integer.MIN_VALUE;
        final int out = (int) Math.ceil(Math.sqrt(best)) - 1;
        return lake.waterY - out;
    }

    static void counted(Kind kind, boolean held) {
        if (kind == Kind.FLOODED) WatershedStats.lakeHollowsFlooded.increment();
        else if (held) WatershedStats.lakeHollowsHeld.increment();
    }
}
