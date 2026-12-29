package com.jaymospowers.power.zfighter.others;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import org.jspecify.annotations.Nullable;

/**
 * The Hush's land ({@link Others#HUSH}): our Overworld's own, with nobody ever in it. No structure is begun there
 * ({@code mixin.OthersBuiltMixin}), and nobody ever took an axe to its woods, so each chunk gets a few of the biggest trees its
 * country grows, with moss round their feet. It's all done as the land is made, off the server's own thread, and nothing after.
 */
public final class HushLand {
	// ---- tuning ----
	/** Old trees tried for in each chunk of woodland, and one in so many chunks of open grass. */
	private static final int TREES = 3, GRASS = 4;
	/** Moss round each: how many spots are tried, and how far out (blocks). */
	private static final int MOSS = 14, MOSS_OUT = 4;

	private HushLand() {
	}

	/** Whether {@code level}, being made, is the Hush. */
	public static boolean its(WorldGenLevel level) {
		return level.getLevel().dimension() == Others.HUSH;
	}

	/** The old trees of {@code chunk}, once all that grows there anyway has been put in. */
	public static void grow(WorldGenLevel level, ChunkGenerator generator, ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		RandomSource random = RandomSource.create(pos.pack() * 31L ^ level.getSeed() ^ 0x48555348L);
		for (int i = 0; i < TREES; i++) {
			int x = pos.getMinBlockX() + random.nextInt(16), z = pos.getMinBlockZ() + random.nextInt(16);
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
			String name = tree(level.getBiome(at), random);
			if (name == null || !level.getFluidState(at).isEmpty() || !soil(level.getBlockState(at.below()))) {
				continue;
			}
			Optional<Holder.Reference<Feature>> tree = level.registryAccess().lookupOrThrow(Registries.FEATURE)
				.get(ResourceKey.create(Registries.FEATURE, Identifier.withDefaultNamespace(name)));
			if (tree.isPresent() && tree.get().value().place(level, generator, random, at)) {
				moss(level, at, random);
			}
		}
	}

	/** The biggest tree that grows in {@code biome} (null: none, or none this time). */
	static @Nullable String tree(Holder<Biome> biome, RandomSource random) {
		if (biome.is(BiomeTags.IS_JUNGLE)) {
			return "mega_jungle_tree";
		}
		if (biome.is(BiomeTags.IS_TAIGA)) {
			return random.nextBoolean() ? "mega_spruce" : "mega_pine";
		}
		if (biome.is(Biomes.DARK_FOREST) || biome.is(Biomes.PALE_GARDEN)) {
			// (as thick as it can be already)
			return null;
		}
		boolean grass = biome.is(Biomes.PLAINS) || biome.is(Biomes.SUNFLOWER_PLAINS) || biome.is(Biomes.MEADOW);
		return biome.is(BiomeTags.IS_FOREST) || grass && random.nextInt(TREES * GRASS) == 0 ? "fancy_oak" : null;
	}

	private static void moss(WorldGenLevel level, BlockPos trunk, RandomSource random) {
		for (int i = 0; i < MOSS; i++) {
			int x = trunk.getX() + random.nextInt(MOSS_OUT * 2 + 1) - MOSS_OUT, z = trunk.getZ() + random.nextInt(MOSS_OUT * 2 + 1) - MOSS_OUT;
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
			if (level.getBlockState(at).isAir() && soil(level.getBlockState(at.below()))) {
				level.setBlock(at, Blocks.MOSS_CARPET.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	private static boolean soil(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS) || state.is(Blocks.PODZOL);
	}
}
