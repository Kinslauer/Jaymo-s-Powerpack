package com.jaymospowers.power.web.reef;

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
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/** Makes the Black Reef out of {@link ReefLand}: each chunk whole, on its own. */
public final class ReefGenerator extends ChunkGenerator {
	public static final MapCodec<ReefGenerator> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(ReefGenerator::new)));

	private final Holder<Biome> biome;

	private ReefGenerator(Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.biome = biome;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Left for {@link #buildTerrain}. */
	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structures, ChunkAccess chunk) {
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		try {
			(region == null ? ReefLand.any() : ReefLand.of(region.getSeed())).fill(chunk, (qx, qy, qz) -> this.biome);
			return CompletableFuture.completedFuture(chunk);
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.error("The Black Reef's chunk {} couldn't be made", chunk.getPos(), e);
			throw e;
		}
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		ReefLand.of(level.getSeed()).hoards(level, chunk);
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	/** (What lives here comes by {@code ReefWorld}.) */
	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return ReefShape.BOTTOM;
	}

	@Override
	public int getMinY() {
		return ReefShape.BOTTOM;
	}

	@Override
	public int getGenDepth() {
		return ReefShape.HEIGHT;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		return ReefLand.any().ground(x, z) + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		int top = ReefLand.any().ground(x, z);
		for (int i = 0; i < column.length; i++) {
			column[i] = (heights.getMinY() + i <= top ? Blocks.BLACKSTONE : Blocks.AIR).defaultBlockState();
		}
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
		lines.add("Black Reef: " + ReefLand.any().ground(pos.getX(), pos.getZ()));
	}
}
