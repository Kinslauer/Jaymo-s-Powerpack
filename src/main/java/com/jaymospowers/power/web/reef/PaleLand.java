package com.jaymospowers.power.web.reef;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * The land inside the black ({@code InsideBlack}): our own Overworld's hills and coasts, whatever they're made by, with the colour and the life gone
 * out of them. It's laid by the Overworld's own generator and then every block of it is turned to a pale one; its seas are solid and white. A
 * grey tree stands here and there, and there's nothing else.
 */
public final class PaleLand extends ChunkGenerator {
	public static final MapCodec<PaleLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.settings),
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(in, in.stable(PaleLand::new)));
	// ---- tuning ----
	/** One chunk in this many has a tree. */
	private static final int TREES = 3;

	private final Holder<NoiseGeneratorSettings> settings;
	private final Holder<Biome> biome;
	private final NoiseBasedChunkGenerator land;
	/** The Overworld's noises from its seed (a level whose generator isn't the game's own is given none). */
	private volatile @Nullable RandomState noises;

	private PaleLand(Holder<NoiseGeneratorSettings> settings, Holder<Biome> biome) {
		super(new FixedBiomeSource(biome));
		this.settings = settings;
		this.biome = biome;
		this.land = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	private RandomState noises(RegistryAccess registries, long seed) {
		RandomState noises = this.noises;
		if (noises == null || noises.seed() != seed) {
			synchronized (this) {
				noises = this.noises;
				if (noises == null || noises.seed() != seed) {
					this.noises = noises = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, this.settings.value());
				}
			}
		}
		return noises;
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		return this.land.buildTerrain(chunk, blender, this.noises(region.registryAccess(), region.getSeed()), structures, manager, region, possibleBiomes)
			.thenApply(PaleLand::paled);
	}

	/** {@code chunk} with every block of it turned. */
	static ChunkAccess paled(ChunkAccess chunk) {
		Map<BlockState, BlockState> turned = new IdentityHashMap<>();
		for (LevelChunkSection section : chunk.getSections()) {
			if (section.hasOnlyAir()) {
				continue;
			}
			section.acquire();
			try {
				for (int i = 0; i < 4096; i++) {
					int x = i & 15, y = i >> 8, z = i >> 4 & 15;
					BlockState was = section.getBlockState(x, y, z);
					BlockState now = turned.computeIfAbsent(was, PaleLand::pale);
					if (now != was) {
						section.setBlockState(x, y, z, now, false);
					}
				}
				section.recalcBlockCounts();
			} finally {
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
		return chunk;
	}

	/** What {@code was} is in there. */
	static BlockState pale(BlockState was) {
		if (was.isAir() || was.is(Blocks.BEDROCK)) {
			return was;
		}
		if (was.getFluidState().is(FluidTags.WATER) || was.is(BlockTags.ICE) || was.is(Blocks.SNOW_BLOCK) || was.is(Blocks.POWDER_SNOW)) {
			return Blocks.SNOW_BLOCK.defaultBlockState();
		}
		if (was.is(BlockTags.DIRT) || was.is(BlockTags.GRASS_BLOCKS) || was.is(Blocks.PODZOL)) {
			return Blocks.PALE_MOSS_BLOCK.defaultBlockState();
		}
		if (was.is(BlockTags.SAND) || was.is(Blocks.GRAVEL)) {
			return Blocks.DIORITE.defaultBlockState();
		}
		return was.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() && was.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
	}

	/** A grey tree, now and then. */
	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		ChunkPos pos = chunk.getPos();
		RandomSource random = RandomSource.create(pos.pack() * 31L ^ level.getSeed() ^ 0x50414C45L);
		if (random.nextInt(TREES) != 0) {
			return;
		}
		int x = pos.getMinBlockX() + random.nextInt(16), z = pos.getMinBlockZ() + random.nextInt(16);
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
		if (level.getBlockState(at.below()).is(Blocks.PALE_MOSS_BLOCK)) {
			level.registryAccess().lookupOrThrow(Registries.FEATURE).get(ResourceKey.create(Registries.FEATURE, Identifier.withDefaultNamespace("pale_oak")))
				.ifPresent(tree -> ((Holder<Feature>) tree).value().place(level, this, random, at));
		}
	}

	/** Nobody ever built there. */
	@Override
	public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates, ResourceKey<Level> level) {
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getGenDepth() {
		return this.land.getGenDepth();
	}

	@Override
	public int getSeaLevel() {
		return this.land.getSeaLevel();
	}

	@Override
	public int getMinY() {
		return this.land.getMinY();
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState randomState) {
		RandomState noises = this.noises;
		return noises == null ? this.getSeaLevel() : this.land.getBaseHeight(x, z, type, level, noises);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
		RandomState noises = this.noises;
		return noises == null ? new NoiseColumn(level.getMinY(), new BlockState[0]) : this.land.getBaseColumn(x, z, level, noises);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
	}
}
