package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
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

/** Makes the six worlds of the Far Shore out of {@link ShoreLand}: each chunk whole, on its own, so nothing else is ever made for it. */
public final class ShoreGenerator extends ChunkGenerator {
	public static final MapCodec<ShoreGenerator> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Codec.STRING.fieldOf("world").forGetter(g -> g.world.key),
		Biome.CODEC.listOf().fieldOf("biomes").forGetter(g -> g.biomes)).apply(in, in.stable(ShoreGenerator::new)));

	private final ShoreWorld world;
	private final List<Holder<Biome>> biomes;
	/** Its land, for whoever makes ground of it without a level round it: a piece of the joined land ({@code pangaea.PangaeaSource}). */
	private volatile ShoreLand known;

	private ShoreGenerator(String world, List<Holder<Biome>> biomes) {
		super(new Biomes(ShoreWorld.valueOf(world.toUpperCase(java.util.Locale.ROOT)), biomes));
		this.world = ShoreWorld.valueOf(world.toUpperCase(java.util.Locale.ROOT));
		this.biomes = List.copyOf(biomes);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Said once, before any piece of it is made. */
	public ShoreGenerator knows(ShoreLand land) {
		this.known = land;
		return this;
	}

	private ShoreLand knows() {
		ShoreLand land = this.known;
		return land == null ? ShoreLand.any(this.world) : land;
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
			(region == null ? this.knows() : ShoreLand.of(this.world, region.getSeed())).fill(chunk, (qx, qy, qz) -> this.biomes.get(biome(this.world, qx, qy, qz) % this.biomes.size()));
			return CompletableFuture.completedFuture(chunk);
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.error("{}'s chunk {} couldn't be made", this.world.key, chunk.getPos(), e);
			throw e;
		}
	}

	/** Everything that grows is in the ground's own making; only what's built is laid after it. */
	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		if (this.world == ShoreWorld.HALFDAY) {
			ShoreTown.lay(level, chunk);
		} else {
			ShoreCamp.of(this.world).lay(level, chunk);
			if (this.world == ShoreWorld.LONGBONE) {
				com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig.lay(level, chunk.getPos());
			}
		}
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	/** (What lives here comes by {@link ShoreLife}.) */
	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return this.world == ShoreWorld.FATHOM ? ShoreLand.SEA : this.world == ShoreWorld.HALFDAY ? ShoreLand.RIVER : -64;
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
		int ground = ShoreLand.any(this.world).ground(x, z);
		return this.world == ShoreWorld.FATHOM && type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG ? Math.max(ground, ShoreLand.SEA) + 1 : ground + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		int top = ShoreLand.any(this.world).ground(x, z);
		for (int i = 0; i < column.length; i++) {
			column[i] = (heights.getMinY() + i <= top ? Blocks.STONE : Blocks.AIR).defaultBlockState();
		}
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
		lines.add("Far Shore: " + this.world.key + " " + ShoreLand.any(this.world).ground(pos.getX(), pos.getZ()));
	}

	/** Which of the world's biomes is there: Halfday's five from night to noon, Twain's two lands. */
	static int biome(ShoreWorld world, int qx, int qy, int qz) {
		int x = QuartPos.toBlock(qx), y = QuartPos.toBlock(qy), z = QuartPos.toBlock(qz);
		return switch (world) {
			case HALFDAY -> ShoreLand.band(x, z);
			case TWAIN -> z > ShoreWorld.OTHER / 2 == y < ShoreWorld.MIDDLE ? 1 : 0;
			default -> 0;
		};
	}

	/** Whose biome lies where, for whatever asks the generator. */
	private static final class Biomes extends BiomeSource {
		private final ShoreWorld world;
		private final List<Holder<Biome>> biomes;

		Biomes(ShoreWorld world, List<Holder<Biome>> biomes) {
			this.world = world;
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
			return (qx, qy, qz) -> this.biomes.get(biome(this.world, qx, qy, qz) % this.biomes.size());
		}
	}
}
