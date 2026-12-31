package com.jaymoskingdoms;

import com.jaymoskingdoms.wild.Anacondas;
import com.jaymoskingdoms.world.animals.Crow;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;

/**
 * Spawn rules that look for a land 32 blocks off ({@link Crow#checkSpawn} on a shore, {@link Anacondas#spawnRule} in a
 * river) are asked as a chunk is made too, where only the chunks beside it may be read: they mustn't stop the server.
 */
public final class ShoreSpawnTests {
	@GameTest
	public void shoreSpawnsLookAboutWhileAChunkIsMade(final GameTestHelper helper) {
		final BlockPos ground = new BlockPos(4, 1, 4);
		helper.setBlock(ground, Blocks.SAND);
		// (a moment for the light)
		helper.runAfterDelay(10, () -> {
			final ServerLevel level = helper.getLevel();
			final BlockPos pos = helper.absolutePos(ground).above();
			final ChunkPos middle = ChunkPos.containing(pos);
			final Holder<Biome> river = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.RIVER);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					level.getChunk(middle.x() + dx, middle.z() + dz).fillBiomesFromNoise((x, y, z) -> river);
				}
			}
			try {
				final ChunkStep step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.SPAWN);
				final StaticCache2D<GenerationChunkHolder> held = StaticCache2D.create(middle.x(), middle.z(), 1,
					(x, z) -> level.getChunkSource().chunkMap.getUpdatingChunkIfPresent(ChunkPos.pack(x, z)));
				final WorldGenRegion region = new WorldGenRegion(level, held, step, level.getChunk(middle.x(), middle.z()));
				boolean threw = false;
				try {
					// (half a chunk more: biome edges are blurred by a few blocks, and may read back into the chunk beside)
					region.getBiome(pos.offset(Crow.SHORE_LAND + 8, 0, 0));
				} catch (ReportedException e) {
					threw = true;
				}
				if (!threw) {
					throw helper.assertionException("the region should refuse a chunk that far off, or this test shows nothing");
				}
				if (!region.canSeeSky(pos) || region.getRawBrightness(pos, 0) <= 8 || !region.getBiome(pos).is(Biomes.RIVER)) {
					throw helper.assertionException("the sand should be a sunlit river bank: sky %s, light %s, biome %s", region.canSeeSky(pos),
						region.getRawBrightness(pos, 0), region.getBiome(pos));
				}
				Crow.checkSpawn(Crow.TYPE, region, EntitySpawnReason.CHUNK_GENERATION, pos, level.getRandom());
				final Boolean snake = Anacondas.spawnRule(region, EntitySpawnReason.CHUNK_GENERATION, pos);
				if (!Boolean.FALSE.equals(snake)) {
					throw helper.assertionException("an anaconda shouldn't come up in a river with no jungle near: %s", snake);
				}
			} finally {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.getChunk(middle.x() + dx, middle.z() + dz).fillBiomesFromNoise(level.uncachedBiomeResolver());
					}
				}
			}
			helper.succeed();
		});
	}
}
