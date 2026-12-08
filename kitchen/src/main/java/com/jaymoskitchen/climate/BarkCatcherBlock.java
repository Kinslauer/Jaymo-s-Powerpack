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
 * A bark rain catcher (Andy's water picks): a bark-lined basin on four sticks, the early rain barrel. It needs no iron
 * (4 tree bark and 4 sticks) and fills with clean rain like the barrel ({@link RainBarrelBlock}), but holds less: a
 * bottle's worth a level, {@link #MOST} levels. A glass bottle, an empty bowl or a waterskin draws a level of clean water.
 */
public class BarkCatcherBlock extends Block {
	public static final int MOST = 2;
	public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, MOST);
	private static final VoxelShape SHAPE = Shapes.or(Block.box(2.0, 6.0, 2.0, 14.0, 10.0, 14.0),
		Block.box(2.0, 0.0, 2.0, 4.0, 6.0, 4.0), Block.box(12.0, 0.0, 2.0, 14.0, 6.0, 4.0),
		Block.box(2.0, 0.0, 12.0, 4.0, 6.0, 14.0), Block.box(12.0, 0.0, 12.0, 14.0, 6.0, 14.0));

	public BarkCatcherBlock(Properties properties) {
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

	@Override
	public void handlePrecipitation(BlockState state, Level level, BlockPos pos, Biome.Precipitation precipitation) {
		if (level.isClientSide() || precipitation != Biome.Precipitation.RAIN || state.getValue(LEVEL) >= MOST) {
			return;
		}
		BlockPos above = pos.above();
		if (level.precipitationAt(above) != Biome.Precipitation.RAIN || !level.canSeeSky(above)
			|| level.getRandom().nextFloat() >= RainBarrelBlock.FILL_CHANCE) {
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
			level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
			level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
		}
		return InteractionResult.SUCCESS;
	}
}
