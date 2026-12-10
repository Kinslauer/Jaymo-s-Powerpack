package com.jaymoskitchen.tanning;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Andy's leather picks: salt crusts, a thin white rind of salt dried out on desert and badlands sand
 * ({@code salt_flats}) and on the floors of dry caves under them and in dripstone caves ({@code cave_salt}). Broken, a
 * crust gives 1 to 3 salt ({@code loot_table/blocks/salt_crust.json}); it needs firm ground under it.
 */
public final class SaltCrusts {
	/** Crusts laid in one patch, at most, and how far across a patch spreads. */
	static final int PATCH = 10, SPREAD = 3;
	/** How far down from where it's placed a cave patch looks for a floor. */
	static final int FLOOR_SEARCH = 16;

	public static Block SALT_CRUST;

	private SaltCrusts() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("salt_crust"));
		SALT_CRUST = Registry.register(BuiltInRegistries.BLOCK, key, new CrustBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.QUARTZ).strength(0.4F).sound(BlockSoundSets.CALCITE).noCollision().noOcclusion().setId(key)));
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKitchen.id("salt_flats"), CrustFeature.FLATS);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKitchen.id("cave_salt"), CrustFeature.CAVES);
		ResourceKey<PlacedFeature> flats = ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("salt_flats"));
		ResourceKey<PlacedFeature> caves = ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("cave_salt"));
		BiomeModifications.addFeature(BiomeSelectors.tag(ConventionalBiomeTags.IS_DESERT).or(BiomeSelectors.tag(BiomeTags.IS_BADLANDS)),
			GenerationStep.Decoration.VEGETAL_DECORATION, flats);
		BiomeModifications.addFeature(BiomeSelectors.tag(ConventionalBiomeTags.IS_DESERT).or(BiomeSelectors.tag(BiomeTags.IS_BADLANDS))
			.or(BiomeSelectors.includeByKey(Biomes.DRIPSTONE_CAVES)), GenerationStep.Decoration.UNDERGROUND_DECORATION, caves);
	}

	/** A crust of salt: a sixteenth of a block thick, walked through, gone if the ground under it goes. */
	public static final class CrustBlock extends Block {
		private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);

		CrustBlock(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return Block.canSupportCenter(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighborState, RandomSource random) {
			return direction == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
		}
	}

	/** A patch of crusts on the sand at the surface, or on a dry cave floor below where it's placed. */
	public record CrustFeature(boolean cave) implements Feature {
		public static final MapCodec<CrustFeature> FLATS = MapCodec.unit(new CrustFeature(false));
		public static final MapCodec<CrustFeature> CAVES = MapCodec.unit(new CrustFeature(true));

		@Override
		public MapCodec<CrustFeature> codec() {
			return cave ? CAVES : FLATS;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			BlockPos centre = cave ? floor(level, origin) : origin;
			if (centre == null) {
				return false;
			}
			int laid = 0;
			int tries = PATCH + random.nextInt(PATCH);
			for (int i = 0; i < tries && laid < PATCH; i++) {
				int x = centre.getX() + random.nextInt(SPREAD * 2 + 1) - SPREAD, z = centre.getZ() + random.nextInt(SPREAD * 2 + 1) - SPREAD;
				int y = cave ? centre.getY() : level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
				BlockPos spot = new BlockPos(x, y, z);
				if (cave && !level.getBlockState(spot).isAir()) {
					// the cave floor rises or falls a step here
					spot = level.getBlockState(spot.below()).isAir() ? spot.below() : spot.above();
				}
				if (fits(level, spot)) {
					level.setBlock(spot, SALT_CRUST.defaultBlockState(), Block.UPDATE_CLIENTS);
					laid++;
				}
			}
			return laid > 0;
		}

		/** Air on sand (at the surface) or on stone (in a cave), with no water beside it. */
		private boolean fits(WorldGenLevel level, BlockPos spot) {
			if (!level.getBlockState(spot).isAir()) {
				return false;
			}
			BlockState ground = level.getBlockState(spot.below());
			boolean firm = cave ? ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.DRIPSTONE_BLOCK) || ground.is(BlockTags.SAND)
				: ground.is(BlockTags.SAND) || ground.is(BlockTags.TERRACOTTA);
			if (!firm) {
				return false;
			}
			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (!level.getFluidState(spot.relative(side)).isEmpty() || !level.getFluidState(spot.below().relative(side)).isEmpty()) {
					return false;
				}
			}
			return true;
		}

		/** The first dry floor below {@code from}: air with stone under it, and not near the sky. */
		private static BlockPos floor(WorldGenLevel level, BlockPos from) {
			BlockPos.MutableBlockPos at = from.mutable();
			for (int i = 0; i < FLOOR_SEARCH; i++, at.move(Direction.DOWN)) {
				if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isSolid()) {
					return level.canSeeSky(at) ? null : at.immutable();
				}
			}
			return null;
		}
	}
}
