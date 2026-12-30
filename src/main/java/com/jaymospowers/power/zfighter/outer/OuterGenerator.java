package com.jaymospowers.power.zfighter.outer;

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
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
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

/** Makes the ground of every {@link OuterWorld} out of {@link OuterLand}: each chunk whole, on its own. One biome to each kind of world, in {@link OuterKind}'s order, and one more to each giant after the first. */
public final class OuterGenerator extends ChunkGenerator {
	public static final MapCodec<OuterGenerator> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Biome.CODEC.listOf().fieldOf("biomes").forGetter(g -> g.biomes)).apply(in, in.stable(OuterGenerator::new)));

	private final List<Holder<Biome>> biomes;

	private OuterGenerator(List<Holder<Biome>> biomes) {
		super(new Biomes(biomes));
		this.biomes = List.copyOf(biomes);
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

	private static OuterWorld at(ChunkAccess chunk) {
		return OuterWorld.at(chunk.getPos().getMinBlockX());
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		OuterWorld world = at(chunk);
		try {
			(region == null ? OuterLand.any(world) : OuterLand.of(world, region.getSeed())).fill(chunk, (qx, qy, qz) -> biome(this.biomes, qx));
			return CompletableFuture.completedFuture(chunk);
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.error("{}'s chunk {} couldn't be made", world.key, chunk.getPos(), e);
			throw e;
		}
	}

	/** Everything that grows is in the ground's own making; only what holds things is put in after it. */
	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		OuterLand.of(at(chunk), level.getSeed()).ruins().chests(level, chunk);
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return OuterLand.SEA;
	}

	@Override
	public int getMinY() {
		return -64;
	}

	@Override
	public int getGenDepth() {
		return 384;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		OuterLand land = OuterLand.any(OuterWorld.at(x));
		return (type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG ? land.ground(x, z) : land.top(x, z)) + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		int top = OuterLand.any(OuterWorld.at(x)).ground(x, z);
		for (int i = 0; i < column.length; i++) {
			column[i] = (heights.getMinY() + i <= top ? Blocks.STONE : Blocks.AIR).defaultBlockState();
		}
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
		OuterWorld world = OuterWorld.at(pos.getX());
		lines.add("Outer world: " + world.key + " " + OuterLand.any(world).ground(pos.getX(), pos.getZ()));
	}

	private static Holder<Biome> biome(List<Holder<Biome>> biomes, int qx) {
		OuterWorld world = OuterWorld.at(QuartPos.toBlock(qx));
		// (each giant has a sky of its own: the first of them the kind's, the rest after all the kinds)
		int which = world.kind == OuterKind.GIANT && world.look > 0 ? OuterKind.values().length + world.look - 1 : world.kind.ordinal();
		return biomes.get(which % biomes.size());
	}

	/** Whose biome lies where, for whatever asks the generator. */
	private static final class Biomes extends BiomeSource {
		private final List<Holder<Biome>> biomes;

		Biomes(List<Holder<Biome>> biomes) {
			this.biomes = List.copyOf(biomes);
		}

		@Override
		protected MapCodec<? extends BiomeSource> codec() {
			throw new UnsupportedOperationException("kept in the generator");
		}

		@Override
		protected Stream<Holder<Biome>> collectPossibleBiomes() {
			return this.biomes.stream();
		}

		@Override
		public BiomeResolver createResolver(Climate.Sampler sampler) {
			return (qx, qy, qz) -> biome(this.biomes, qx);
		}
	}
}
