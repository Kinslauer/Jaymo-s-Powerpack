package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.compat.OneDimension;
import com.AdamNew.dynamicwaters.platform.Platform;
import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Keeps this mod's own rivers and lakes full beside Flowing Fluids (Jaymo's Powers). There water is finite, and only the
 * seas, rivers and swamps at sea level refill, so every stream and lake above the sea ran out over its first step within
 * minutes of somebody coming near and was left in part-full scraps.
 * <p>
 * A column's water level isn't stored anywhere, so it is worked out again with the same carving that laid it, a chunk at a
 * time and off the server thread. Water at or under that level is the river's: it stays full and doesn't run off. Where
 * the river steps down it pours, as vanilla's does, and the pour goes when the water over it does. Dig into its bank and it
 * runs out through the hole as ordinary finite water, up to {@link #SPILL} blocks of it. All other water is Flowing Fluids'.
 */
public final class RiverHold {
    /** A column with no river or lake in it. */
    public static final int NONE = Integer.MIN_VALUE;
    /** How much water one dug block lets out of a river, in eighths of a block (128 blocks). */
    static final int SPILL = 128 * 8;

    private static final int FULL = 8;
    private static final int CHUNK_LIMIT = 8192;
    private static final int OPENED_LIMIT = 4096;

    /** One chunk's water levels and beds, by x + z * 16. */
    record Hold(int[] level, int[] bed) {
    }

    private static final Hold DRY = new Hold(null, null);

    private static final ConcurrentHashMap<Long, Hold> HOLDS = new ConcurrentHashMap<>();
    private static final Set<Long> WORKING = ConcurrentHashMap.newKeySet();
    /** Blocks taken away beside a river since the server started, with what may still run in. Server thread only. */
    private static final Long2IntLinkedOpenHashMap OPENED = new Long2IntLinkedOpenHashMap();
    private static volatile int generation;
    private static Boolean finiteWater;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "DynamicWaters-RiverHold");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    static {
        OPENED.defaultReturnValue(-1);
    }

    private RiverHold() {
    }

    static void reset() {
        generation++;
        HOLDS.clear();
        WORKING.clear();
        OPENED.clear();
    }

    private static boolean applies(ServerLevel level, int y) {
        if (finiteWater == null) finiteWater = Platform.isModLoaded("flowing_fluids");
        return finiteWater && level.dimension() == Level.OVERWORLD && y >= HydrologyManager.getSeaLevel();
    }

    /** This chunk's levels, or null while they are being worked out. */
    private static Hold hold(ServerLevel level, int x, int z) {
        final long key = ChunkPos.pack(x >> 4, z >> 4);
        final Hold known = HOLDS.get(key);
        if (known != null) return known;
        final ChunkGenerator generator = OneDimension.generator(level);
        if (!(generator instanceof NoiseBasedChunkGenerator)) return DRY;
        if (WORKING.add(key)) {
            final RandomState random = OneDimension.randomState(level);
            final int sea = generator.getSeaLevel(), asked = generation;
            WORKER.execute(() -> {
                Hold made = DRY;
                try {
                    if (asked == generation) made = workOut(x >> 4, z >> 4, sea, generator, random);
                } catch (Throwable e) {
                    com.mojang.logging.LogUtils.getLogger().error("[Dynamic Waters] Couldn't work out the river levels of chunk {} {}",
                            x >> 4, z >> 4, e);
                }
                if (asked == generation) {
                    if (HOLDS.size() >= CHUNK_LIMIT) HOLDS.clear();
                    HOLDS.put(key, made);
                    WORKING.remove(key);
                }
            });
        }
        return null;
    }

    /** The carving's own answer for each column of a chunk, from the ground its terrain has. */
    static Hold workOut(int chunkX, int chunkZ, int sea, ChunkGenerator generator, RandomState random) {
        final int startX = chunkX << 4, startZ = chunkZ << 4;
        final int[] ground = new int[256];
        for (int i = 0; i < 256; i++) {
            ground[i] = CoarseHeightField.trueSurfaceAt(startX + (i & 15), startZ + (i >> 4), generator, random) - 1;
        }
        final int[] level = new int[256], bed = new int[256];
        Arrays.fill(level, NONE);
        boolean any = false;
        LakeHollows.setChunkGround(startX, startZ, ground);
        try {
            for (int i = 0; i < 256; i++) {
                final HydrologyManager.RiverCarving c = HydrologyManager.calculateRiverCarving(startX + (i & 15), startZ + (i >> 4),
                        ground[i], sea, generator, HydrologyManager.getDummyAccessor(), random);
                if (!HydrologyManager.holdsWater(c)) continue;
                level[i] = c.waterLevel;
                bed[i] = c.targetY;
                // rivers at the sea's level are Flowing Fluids' to refill, but a stream above them pours into them
                any |= c.waterLevel >= sea;
            }
        } finally {
            LakeHollows.clearChunkGround();
        }
        return any ? new Hold(level, bed) : DRY;
    }

    /** For the game tests: these levels for a chunk's columns, beside any given before, as if they had been worked out. */
    public static void put(int chunkX, int chunkZ, int[] level, int[] bed) {
        HOLDS.merge(ChunkPos.pack(chunkX, chunkZ), new Hold(level, bed), (before, now) -> {
            if (before.level == null) return now;
            for (int i = 0; i < 256; i++) {
                if (now.level[i] != NONE) continue;
                now.level[i] = before.level[i];
                now.bed[i] = before.bed[i];
            }
            return now;
        });
    }

    private static int levelIn(Hold hold, int x, int z) {
        return hold == null || hold.level == null ? NONE : hold.level[(x & 15) + (z & 15) * 16];
    }

    private static boolean rivers(Hold hold, int x, int y, int z) {
        final int top = levelIn(hold, x, z);
        return top != NONE && y <= top && y > hold.bed[(x & 15) + (z & 15) * 16];
    }

    /** What stands there, or stone where the land isn't loaded, so nothing runs that way. */
    private static BlockState at(ServerLevel level, BlockPos pos) {
        final LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Blocks.STONE.defaultBlockState() : chunk.getBlockState(pos);
    }

    private static boolean fullWater(BlockState state) {
        return state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && state.getFluidState().getAmount() == FULL;
    }

    private static boolean water(FluidState fluid) {
        return fluid.is(Fluids.WATER) || fluid.is(Fluids.FLOWING_WATER);
    }

    private static void set(ServerLevel level, BlockPos pos, FluidState water) {
        level.setBlock(pos, water.createLegacyBlock(), 3);
    }

    /** A water tick, before Flowing Fluids sees it. True when this was the river's water and has been dealt with. */
    public static boolean tick(ServerLevel level, BlockPos pos, FluidState fluid) {
        if (!applies(level, pos.getY()) || !water(fluid)) return false;
        final int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        final Hold hold = hold(level, x, z);
        if (hold == null) {
            level.scheduleTick(pos, fluid.getType(), 10 + level.getRandom().nextInt(10));
            return true;
        }
        final int top = levelIn(hold, x, z);
        if (top == NONE) return false;
        if (y > top) return poured(level, pos, fluid, top);
        if (!rivers(hold, x, y, z)) return false;

        final BlockState state = at(level, pos);
        if (state.getBlock() instanceof LiquidBlock && fluid.getAmount() < FULL) set(level, pos, Fluids.WATER.defaultFluidState());

        boolean again = false;
        for (Direction side : Direction.values()) {
            if (side == Direction.UP) continue;
            final BlockPos to = pos.relative(side);
            final BlockState there = at(level, to);
            if (!there.isAir() && !(there.getBlock() instanceof LiquidBlock && water(there.getFluidState()))) continue;
            final int amount = there.getFluidState().getAmount();
            if (amount == FULL) continue;
            final Hold next = hold(level, to.getX(), to.getZ());
            if (next == null) {
                again = true;
                continue;
            }
            final long key = to.asLong();
            if (rivers(next, to.getX(), to.getY(), to.getZ())) {
                // the river's own place: full again if it was emptied, dug out or run half dry
                if (amount > 0 || OPENED.remove(key) >= 0 || standsInRiver(level, to)) set(level, to, Fluids.WATER.defaultFluidState());
                continue;
            }
            final int nextTop = levelIn(next, to.getX(), to.getZ());
            if (side != Direction.DOWN && y == top && nextTop != NONE && nextTop < y) {
                if (amount == 0) set(level, to, Fluids.FLOWING_WATER.defaultFluidState()
                        .setValue(net.minecraft.world.level.material.FlowingFluid.LEVEL, 7)
                        .setValue(net.minecraft.world.level.material.FlowingFluid.FALLING, false));
                continue;
            }
            final int left = OPENED.get(key);
            if (left <= 0) {
                if (left == 0) OPENED.remove(key);
                continue;
            }
            final int give = Math.min(left, FULL - amount);
            OPENED.put(key, left - give);
            set(level, to, amount + give == FULL ? Fluids.WATER.defaultFluidState() : Fluids.WATER.getFlowing(amount + give, false));
            again |= left > give;
        }
        if (again) level.scheduleTick(pos, Fluids.WATER, 10);
        return true;
    }

    /** Water over the river's level in a river's column: a pour from the step above, or something the river takes in. */
    private static boolean poured(ServerLevel level, BlockPos pos, FluidState fluid, int top) {
        final int y = pos.getY();
        // no higher than the step beside it: water further up is somebody's own (a tower, an island in the sky)
        int step = NONE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            step = Math.max(step, levelIn(hold(level, pos.getX() + side.getStepX(), pos.getZ() + side.getStepZ()),
                    pos.getX() + side.getStepX(), pos.getZ() + side.getStepZ()));
        }
        boolean fed = false, beside = false;
        final BlockState over = at(level, pos.above());
        if (y < step && over.getBlock() instanceof LiquidBlock && water(over.getFluidState())) fed = true;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (fed) break;
            final BlockPos from = pos.relative(side);
            final BlockState there = at(level, from);
            if (!fullWater(there)) continue;
            beside |= there.getFluidState().isSource();
            final Hold next = hold(level, from.getX(), from.getZ());
            fed = next == null || rivers(next, from.getX(), y, from.getZ());
        }
        if (fed) {
            final BlockPos under = pos.below();
            if (at(level, under).isAir()) {
                set(level, under, Fluids.WATER.getFlowing(FULL, true));
            }
            return true;
        }
        if (y != top + 1) return false;
        // a level sheet of still water one block over ours: the ground was read a block out here, so leave it be
        if (fluid.isSource() && beside) return true;
        if (!fullWater(at(level, pos.below())) || !(at(level, pos).getBlock() instanceof LiquidBlock)) return false;
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        return true;
    }

    /** Vanilla's rule for a new source: full water on two sides, and full water under it. */
    private static boolean standsInRiver(ServerLevel level, BlockPos pos) {
        if (!fullWater(at(level, pos.below()))) return false;
        int sides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (at(level, pos.relative(side)).getFluidState().isSource()) sides++;
        }
        return sides >= 2;
    }

    /**
     * Something was taken away. If a river stands beside or over the hole it may run in: all the way back up if this was the
     * river's own water or bed, and as finite water if it was a solid block of the bank. Water that runs off by itself
     * never counts, or a leak would go on for ever.
     */
    public static void changed(ServerLevel level, BlockPos pos, BlockState old, BlockState now) {
        if (!now.isAir() || old.isAir() || !applies(level, pos.getY())) return;
        final boolean solid = old.getFluidState().isEmpty() && old.isSolid();
        if (!solid && !(old.getBlock() instanceof LiquidBlock && water(old.getFluidState()))) return;
        boolean beside = false;
        for (Direction side : Direction.values()) {
            if (side != Direction.DOWN && at(level, pos.relative(side)).getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                beside = true;
                break;
            }
        }
        if (!beside) return;
        final long key = pos.asLong();
        if (OPENED.containsKey(key)) return;
        if (OPENED.size() >= OPENED_LIMIT) OPENED.removeFirstInt();
        OPENED.put(key, solid ? SPILL : 0);
    }
}
