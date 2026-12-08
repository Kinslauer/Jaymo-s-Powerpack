package com.jaymoskitchen.climate;

import com.jaymoskitchen.season.Season;
import com.jaymoskitchen.season.Seasons;
import com.jaymoskitchen.season.Tropics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A dew cloth (Andy's water picks): a cloth of wool spread out on sticks. Laid on grass, dirt or sand open to the sky,
 * it gathers dew overnight ({@link #WET}): more in spring and autumn ({@link #DEW_CHANCE}), less in summer, some in a
 * desert (cold nights), none in winter's frost. In the morning, wring it out ({@link #wring}): with a glass bottle, an
 * empty bowl or a waterskin for a bottle of clean water, or empty-handed straight into your mouth. It can only be wrung
 * by day, so a cloth gives one bottle a night.
 */
public class DewClothBlock extends Block {
	public static final BooleanProperty WET = BooleanProperty.create("wet");
	/** The share of the game's random ticks on a dry cloth at night that wet it: spring and autumn, summer, and dry lands. */
	static final float DEW_CHANCE = 0.3F, SUMMER_CHANCE = 0.15F, DRY_LAND_CHANCE = 0.1F;
	/** Lands this warm and this dry are deserts here. */
	static final float DESERT_WARM = 1.5F;
	private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0);

	public DewClothBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(WET, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(WET);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos,
		Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		return direction == Direction.DOWN && !canSurvive(state, level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
			: super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return !state.getValue(WET);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.isBrightOutside() || !level.canSeeSky(pos.above()) || !onEarth(level, pos)) {
			return;
		}
		if (random.nextFloat() < chance(level, pos)) {
			level.setBlock(pos, state.setValue(WET, true), Block.UPDATE_ALL);
		}
	}

	/** Laid on grass, dirt or sand. */
	private static boolean onEarth(Level level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.is(net.minecraft.tags.BlockTags.DIRT) || below.is(net.minecraft.tags.BlockTags.SAND);
	}

	/** Dew tonight, by the season and the land. */
	static float chance(Level level, BlockPos pos) {
		Biome biome = level.getBiome(pos).value();
		if (!biome.hasPrecipitation() && biome.getBaseTemperature() >= DESERT_WARM) {
			// a desert: cold nights, some dew all year
			return DRY_LAND_CHANCE;
		}
		if (Tropics.at(level, pos)) {
			return DEW_CHANCE;
		}
		Season season = Seasons.of(level);
		return switch (season) {
			case WINTER -> 0.0F;
			case SUMMER -> SUMMER_CHANCE;
			default -> DEW_CHANCE;
		};
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!state.getValue(WET) || !level.isBrightOutside() || !WaterSources.takesWater(held)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!level.isClientSide() && WaterSources.giveClean(player, hand, held)) {
			wring(level, pos, state);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!state.getValue(WET) || !level.isBrightOutside()) {
			return InteractionResult.PASS;
		}
		if (player instanceof net.minecraft.server.level.ServerPlayer server) {
			// wrung straight into the mouth
			Thirst.drink(server, Thirst.CLEAN_BOTTLE, true, 0.0F);
			wring(level, pos, state);
		}
		return InteractionResult.SUCCESS;
	}

	private static void wring(Level level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state.setValue(WET, false), Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.WET_SPONGE_DRIES, SoundSource.BLOCKS, 0.6F, 1.3F);
		level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.8F, 1.0F);
		level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
		if (level instanceof ServerLevel server) {
			server.sendParticles(ParticleTypes.FALLING_WATER, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 8, 0.3, 0.05, 0.3, 0.0);
		}
	}
}
