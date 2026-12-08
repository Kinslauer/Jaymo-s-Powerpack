package com.jaymoskitchen.climate;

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
 * A sun still (Andy's water picks): a glass block and a bowl set over a one-block hole of any water, sea water too. In
 * the sun it turns the water below into clean water in the bowl: {@link #MOST} bottles' worth over a sunny day. Rain,
 * night, a roof or no water under it, and nothing gathers. A glass bottle, an empty bowl or a waterskin draws a level.
 */
public class SunStillBlock extends Block {
	public static final int MOST = 2;
	public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, MOST);
	/**
	 * The share of the game's random ticks in sunlight that gather a level. A block gets about 9 random ticks over a day's
	 * light (at the game's usual speed), so about two levels a sunny day.
	 */
	static final float GATHER_CHANCE = 0.23F;
	private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 7.0, 15.0);

	public SunStillBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(LEVEL, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LEVEL);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	/** It sits over water: a water block (a source) right under it. */
	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getFluidState(pos.below()).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos,
		Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		return direction == Direction.DOWN && !canSurvive(state, level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
			: super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return state.getValue(LEVEL) < MOST;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos above = pos.above();
		if (!level.isBrightOutside() || level.isRainingAt(above) || !level.canSeeSky(above) || random.nextFloat() >= GATHER_CHANCE) {
			return;
		}
		level.setBlock(pos, state.setValue(LEVEL, state.getValue(LEVEL) + 1), Block.UPDATE_ALL);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (state.getValue(LEVEL) <= 0 || !WaterSources.takesWater(held)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!level.isClientSide() && WaterSources.giveClean(player, hand, held)) {
			level.setBlock(pos, state.setValue(LEVEL, state.getValue(LEVEL) - 1), Block.UPDATE_ALL);
			level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.1F);
			level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(LEVEL) < MOST && level.isBrightOutside() && random.nextInt(6) == 0) {
			// beads of water running down the glass
			level.addParticle(ParticleTypes.DRIPPING_WATER, pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 0.4,
				pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0.0, 0.0, 0.0);
		}
	}
}
