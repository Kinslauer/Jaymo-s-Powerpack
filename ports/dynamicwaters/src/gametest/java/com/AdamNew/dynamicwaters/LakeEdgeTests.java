package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.terrain.CoarseHeightField;
import com.AdamNew.dynamicwaters.terrain.WatershedLake;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

/** Lakes on real land, carved a chunk at a time as the game does it. Nothing is generated: only the carving's sums. */
public final class LakeEdgeTests {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final int COLUMNS = 1500;
    /** The regions of a lake at Y 94 that ended in walls of water up to 13 blocks high on its chunk borders (this seed). */
    private static final int LAKE_FROM_X = -7, LAKE_Z = 4;

    private record Land(NoiseBasedChunkGenerator generator, RandomState random) {
    }

    private static Land land(GameTestHelper helper) {
        final var access = helper.getLevel().registryAccess();
        final var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        final var biomes = MultiNoiseBiomeSource.createFromPreset(access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        return new Land(new NoiseBasedChunkGenerator(biomes, settings),
                RandomState.create(access.lookupOrThrow(Registries.NOISE), 20261231L, settings.value()));
    }

    private static void away(GameTestHelper helper, java.util.function.Supplier<String> work) {
        // off the server thread, where the river planner may build its regions; test ticks don't wait, so this does
        final String wrong = CompletableFuture.supplyAsync(work).join();
        if (wrong != null) throw helper.assertionException(Component.literal(wrong));
        helper.succeed();
    }

    /** The ground a lake reads across a chunk border is the ground the game makes there, caves and all. */
    @GameTest(environment = "dynamicwaters-test:real_land")
    public void lakesReadTheRealGround(GameTestHelper helper) {
        final Land land = land(helper);
        away(helper, () -> {
            final var random = new java.util.Random(7);
            int planned = 0, real = 0;
            long spent = 0;
            for (int i = 0; i < COLUMNS; i++) {
                final int x = random.nextInt(40000) - 20000, z = random.nextInt(40000) - 20000;
                final int made = land.generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                        HydrologyManager.getDummyAccessor(), land.random);
                if (CoarseHeightField.surfaceAt(x, z, land.generator, land.random) != made) planned++;
                final long from = System.nanoTime();
                if (CoarseHeightField.trueSurfaceAt(x, z, land.generator, land.random) != made) real++;
                spent += System.nanoTime() - from;
            }
            LOGGER.info("dynamicwaters-test: of {} columns, {} were read wrong with the caves filled in, {} with them ({} us each)",
                    COLUMNS, planned, real, spent / 1000 / COLUMNS);
            return real * 100 <= COLUMNS ? null : real + " of " + COLUMNS + " columns read wrong";
        });
    }

    /** Where a lake crosses a chunk border, the water has water, ground or a bank on the other side. */
    @GameTest(environment = "dynamicwaters-test:real_land")
    public void lakesAreHeldAcrossChunkBorders(GameTestHelper helper) {
        final Land land = land(helper);
        HydrologyManager.setSeaLevel(land.generator.getSeaLevel());
        HydrologyManager.setSeed(20261231L);
        away(helper, () -> {
            final Map<Long, int[][]> chunks = new HashMap<>();
            final int sea = land.generator.getSeaLevel();
            int lakes = 0;
            for (int rx = LAKE_FROM_X; rx <= LAKE_FROM_X + 1; rx++) {
                for (WatershedLake lake : HydrologyManager.getWatershedRegion(rx, LAKE_Z, land.generator,
                        HydrologyManager.getDummyAccessor(), land.random).lakes) {
                    if (lake.waterY <= sea) continue;
                    lakes++;
                    for (int x = rx * 256 - 128; x < rx * 256 + 384; x += 4) {
                        for (int z = LAKE_Z * 256 - 128; z < LAKE_Z * 256 + 384; z += 4) {
                            if (!lake.inside(x, z)) continue;
                            for (int k = 0; k < 9; k++) {
                                chunks.computeIfAbsent(ChunkPos.pack((x >> 4) + k % 3 - 1, (z >> 4) + k / 3 - 1), key -> carve(key, sea, land));
                            }
                        }
                    }
                }
            }
            int border = 0, inside = 0, edges = 0;
            for (var e : chunks.entrySet()) {
                final int cx = ChunkPos.getX(e.getKey()), cz = ChunkPos.getZ(e.getKey());
                for (int i = 0; i < 256; i++) {
                    final int water = e.getValue()[1][i];
                    if (water < sea) continue;
                    for (int d = 0; d < 4; d++) {
                        final int x = (cx << 4) + (i & 15) + (d == 0 ? 1 : d == 1 ? -1 : 0), z = (cz << 4) + (i >> 4) + (d == 2 ? 1 : d == 3 ? -1 : 0);
                        final int[][] next = chunks.get(ChunkPos.pack(x >> 4, z >> 4));
                        if (next == null) continue;
                        final int j = (x & 15) + (z & 15) * 16;
                        final boolean crosses = x >> 4 != cx || z >> 4 != cz;
                        if (crosses) edges++;
                        // ground, a bank or water (a stream may step down into lower water)
                        if (next[0][j] >= water || next[1][j] > next[0][j]) continue;
                        if (crosses) border++;
                        else inside++;
                    }
                }
            }
            LOGGER.info("dynamicwaters-test: {} lakes in {} chunks: {} of {} edges on chunk borders hold nothing back, {} inside chunks",
                    lakes, chunks.size(), border, edges, inside);
            return edges > 500 && border * 200 <= edges ? null : border + " of " + edges + " edges on chunk borders hold nothing back";
        });
    }

    /** What the carving leaves of a chunk: its ground, and its water over the sea. */
    private static int[][] carve(long key, int sea, Land land) {
        final int startX = ChunkPos.getX(key) << 4, startZ = ChunkPos.getZ(key) << 4;
        final int[] made = new int[256], ground = new int[256], water = new int[256];
        for (int i = 0; i < 256; i++) {
            made[i] = land.generator.getBaseHeight(startX + (i & 15), startZ + (i >> 4), Heightmap.Types.OCEAN_FLOOR_WG,
                    HydrologyManager.getDummyAccessor(), land.random) - 1;
        }
        LakeHollows.setChunkGround(startX, startZ, made);
        for (int i = 0; i < 256; i++) {
            final HydrologyManager.RiverCarving c = HydrologyManager.calculateRiverCarving(startX + (i & 15), startZ + (i >> 4), made[i], sea,
                    land.generator, HydrologyManager.getDummyAccessor(), land.random);
            ground[i] = c.modifies ? c.targetY : made[i];
            water[i] = HydrologyManager.holdsWater(c) ? c.waterLevel : Integer.MIN_VALUE;
        }
        LakeHollows.clearChunkGround();
        return new int[][] {ground, water};
    }
}
