package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * Makes a level out of the joined land ({@link PangaeaLand}): each chunk's ground, then what grows and lies on it, which each
 * world's own generator puts there for its own pieces. Nothing is built on it.
 */
public final class PangaeaGenerator extends ChunkGenerator {
	public static final MapCodec<PangaeaGenerator> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(RegistryOps.retrieveElement(Biomes.DEEP_OCEAN))
		.apply(in, in.stable(PangaeaGenerator::new)));

	private PangaeaGenerator(Holder.Reference<Biome> sea) {
		super(new FixedBiomeSource(sea));
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	private static PangaeaLand land() {
		PangaeaLand land = Pangaea.trial();
		if (land == null) {
			throw new IllegalStateException("The joined land was asked for with no server running");
		}
		return land;
	}

	/** Left for {@link #buildTerrain}, which knows whose ground each column is. */
	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structures, ChunkAccess chunk) {
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager biomes, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		try {
			return land().fill(chunk);
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.error("The joined land's chunk {} couldn't be begun", chunk.getPos(), e);
			throw e;
		}
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		land().dress(level, chunk, structures);
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
		ChunkPos pos = region.getCenter();
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
		random.setDecorationSeed(region.getSeed(), pos.getMinBlockX(), pos.getMinBlockZ());
		NaturalSpawner.spawnMobsForChunkGeneration(region, pos.getMiddleBlockPosition(region.getMaxY()), pos, random);
	}

	@Override
	public int getSeaLevel() {
		PangaeaLand land = Pangaea.trial();
		return land == null ? 63 : land.sea();
	}

	@Override
	public int getMinY() {
		return -64;
	}

	@Override
	public int getGenDepth() {
		return 384;
	}

	/** Near enough: the common line the pieces are drawn to. */
	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		return land().about(x, z);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		int top = land().about(x, z);
		for (int i = 0; i < column.length; i++) {
			column[i] = (heights.getMinY() + i < top ? Blocks.STONE : Blocks.AIR).defaultBlockState();
		}
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
		PangaeaPlan.Spot spot = land().plan().at(pos.getX(), pos.getZ());
		lines.add("Joined land: " + (spot.land() ? spot.world().name() : "sea") + " " + spot.cellX() + " " + spot.cellZ());
	}
}
