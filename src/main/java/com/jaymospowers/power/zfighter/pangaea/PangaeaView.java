package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.compat.Stacked;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * The joined land as something that asks a world's generator how high it is and what grows there sees it, without any of it being
 * made: for home's ball in deep space ({@code HomeMap}). It makes no chunks.
 */
public final class PangaeaView extends ChunkGenerator {
	private final PangaeaLand land;

	private PangaeaView(PangaeaLand land, BiomeSource biomes) {
		super(biomes);
		this.land = land;
	}

	/** Which joining the Overworld is the land of now and what has come down on it since (0: none, the old land). A map made for one doesn't fit another. */
	public static int round() {
		PangaeaJoined joined = PangaeaJoined.now();
		return joined == null ? 0 : joined.round() * 100 + joined.landed().size();
	}

	/** The Overworld's ground as it is now: {@code own}, or the joined land's if the lands have joined. */
	public static Stacked.Ground now(MinecraftServer server, Stacked.Ground own) {
		PangaeaLand land = PangaeaJoined.now() == null ? null : Pangaea.land(server.overworld());
		if (land == null) {
			return own;
		}
		return new Stacked.Ground(new PangaeaView(land, new Biomes(land)), own.randomState(), own.heights(), own.shift(), own.structures());
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		throw new UnsupportedOperationException("only for looking at");
	}

	@Override
	public java.util.concurrent.CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures, BiomeManager biomes,
		WorldGenRegion region, java.util.Set<Holder<Biome>> possibleBiomes) {
		throw new UnsupportedOperationException("only for looking at");
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return this.land.sea() - this.land.up();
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
		return this.land.bed(x, z) - this.land.up();
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		throw new UnsupportedOperationException("only for looking at");
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}

	/** Whose biome lies where: each piece's own world's, from where its ground is taken. */
	private static final class Biomes extends BiomeSource {
		private final PangaeaLand land;

		Biomes(PangaeaLand land) {
			this.land = land;
		}

		@Override
		protected MapCodec<? extends BiomeSource> codec() {
			throw new UnsupportedOperationException("only for looking at");
		}

		@Override
		protected Stream<Holder<Biome>> collectPossibleBiomes() {
			return Stream.empty();
		}

		@Override
		public BiomeResolver createResolver(Climate.Sampler sampler) {
			// (one for each world, made as it's needed: a resolver belongs to the thread that asked for it)
			java.util.Map<PangaeaPlan.World, BiomeResolver> own = new java.util.EnumMap<>(PangaeaPlan.World.class);
			return (qx, qy, qz) -> this.land.biome(QuartPos.toBlock(qx), QuartPos.toBlock(qz), qy,
				source -> own.computeIfAbsent(source.world, w -> source.ground.generator().getBiomeSource().createUncachedResolver(source.ground.randomState())));
		}
	}
}
