package com.jaymoskitchen.climate;

import net.minecraft.core.particles.BubbleColumnUpParticleOptions;
import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;

/**
 * Springs in the hills (Andy's water picks): a source of water bubbling up out of a mossy {@link #SPRING_ROCK} in a
 * hillside, spilling a short trickle downhill, in hills, mountains and forests, about one every few hundred blocks
 * ({@code data/jaymoskitchen/worldgen/placed_feature/hill_spring.json}). Spring water is always clean, the trickle below
 * it too ({@link #near}), and it renews: the rock fills its source again whenever it's taken ({@link SpringRockBlock}).
 * Broken, the rock is only mossy cobblestone, and the spring is gone.
 */
public final class Springs {
	/** Water this near a spring rock (blocks across) and this far up or down from it is spring water. */
	static final int NEAR = 5, BELOW = 1, ABOVE = 5;

	public static Block SPRING_ROCK;

	private Springs() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("spring_rock"));
		SPRING_ROCK = Registry.register(BuiltInRegistries.BLOCK, key, new SpringRockBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(2.0F, 6.0F).sound(BlockSoundSets.STONE).randomTicks().setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("spring_rock"));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(SPRING_ROCK, new Item.Properties().useBlockDescriptionPrefix().setId(itemKey)));
		// a point of interest, so a spring can be found from afar (Kingdoms' villagers point the way to the nearest)
		com.jaymoskitchen.mixin.PoiTypesInvoker.jaymoskitchen$register(ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKitchen.id("spring")),
			java.util.Set.copyOf(SPRING_ROCK.getStateDefinition().getPossibleStates()), 0, 1);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKitchen.id("hill_spring"), HillSpringFeature.CODEC);
		ResourceKey<PlacedFeature> placed = ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("hill_spring"));
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_HILL).or(BiomeSelectors.tag(BiomeTags.IS_MOUNTAIN))
			.or(BiomeSelectors.tag(BiomeTags.IS_FOREST)), GenerationStep.Decoration.FLUID_SPRINGS, placed);
	}

	/** Whether the water at {@code pos} runs from a spring: a spring rock near enough, at or above it. */
	public static boolean near(Level level, BlockPos pos) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = -BELOW; dy <= ABOVE; dy++) {
			for (int dx = -NEAR; dx <= NEAR; dx++) {
				for (int dz = -NEAR; dz <= NEAR; dz++) {
					at.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					if (level.getBlockState(at).is(SPRING_ROCK)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** The spring's rock: it fills the water source above it again, and bubbles. */
	public static final class SpringRockBlock extends Block {
		SpringRockBlock(Properties properties) {
			super(properties);
		}

		@Override
		protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			BlockPos above = pos.above();
			BlockState over = level.getBlockState(above);
			if (over.isAir() || over.is(Blocks.WATER) && !over.getFluidState().isSource()) {
				// welling up again
				level.setBlock(above, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
			}
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			BlockPos above = pos.above();
			if (!level.getFluidState(above).is(net.minecraft.tags.FluidTags.WATER)) {
				return;
			}
			// bubbles rising through the spring, and now and then its trickle
			level.addParticle(BubbleColumnUpParticleOptions.HALF_POP, pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 1.05,
				pos.getZ() + 0.3 + random.nextDouble() * 0.4, 0.0, 0.04, 0.0);
			if (random.nextInt(40) == 0) {
				level.playLocalSound(above, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, 0.4F, 1.2F + random.nextFloat() * 0.3F, false);
			}
		}
	}

	/** A spring in a hillside: a source on a spring rock, walled by the hill on two sides or more, open downhill. */
	public record HillSpringFeature() implements Feature {
		public static final MapCodec<HillSpringFeature> CODEC = MapCodec.unit(HillSpringFeature::new);
		/** Spots looked at around the placed one, in this chunk. */
		static final int TRIES = 12, SPREAD = 6;

		@Override
		public MapCodec<HillSpringFeature> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			for (int i = 0; i < TRIES; i++) {
				BlockPos spot = i == 0 ? origin : origin.offset(random.nextInt(SPREAD * 2 + 1) - SPREAD, 0, random.nextInt(SPREAD * 2 + 1) - SPREAD);
				spot = new BlockPos(spot.getX(), level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG,
					spot.getX(), spot.getZ()), spot.getZ());
				if (fits(level, spot)) {
					level.setBlock(spot.below(), SPRING_ROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(spot, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.scheduleTick(spot, Fluids.WATER, 0);
					return true;
				}
			}
			return false;
		}

		/** Ground of stone or earth under it, the hill round it on two sides or more, and at least one side open and lower. */
		private static boolean fits(WorldGenLevel level, BlockPos spot) {
			BlockState ground = level.getBlockState(spot.below());
			if (!level.getBlockState(spot).isAir() || !(ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(BlockTags.DIRT))) {
				return false;
			}
			int walls = 0;
			boolean downhill = false;
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos next = spot.relative(side);
				BlockState beside = level.getBlockState(next);
				if (beside.isSolid()) {
					walls++;
				} else if (beside.isAir() && level.getBlockState(next.below()).isAir()) {
					downhill = true;
				}
			}
			return walls >= 2 && downhill;
		}
	}
}
