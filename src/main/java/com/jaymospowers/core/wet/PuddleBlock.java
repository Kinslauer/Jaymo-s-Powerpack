package com.jaymospowers.core.wet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A thin puddle lying on the ground, joined to the puddles beside it. Ported from Puddles &amp; Floods' {@code PuddleBlock}
 * (MIT, pigcart; {@code licenses/puddles-floods}). It has no shape, so nothing bumps into it or clicks on it, and
 * anything can be put in its place. Only clients ever lay one ({@code client/wet/PuddlesClient}); it is never in the world the
 * server keeps ({@link Puddles}).
 *
 * <p>{@link #LOW}: it lies on a dirt path, a pixel lower than on a whole block.
 */
public final class PuddleBlock extends Block {
	public static final BooleanProperty NORTH = BlockStateProperties.NORTH, EAST = BlockStateProperties.EAST,
		SOUTH = BlockStateProperties.SOUTH, WEST = BlockStateProperties.WEST;
	public static final BooleanProperty LOW = BooleanProperty.create("low");

	public PuddleBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false)
			.setValue(WEST, false).setValue(LOW, false));
	}

	/** This puddle as it lies at {@code pos}: how low, and which sides run on with no edge of their own. */
	public BlockState at(BlockGetter level, BlockPos pos) {
		int floor = Puddles.floor(level, pos.below());
		return this.defaultBlockState().setValue(LOW, floor == Puddles.PATH)
			.setValue(NORTH, joins(level, pos.north(), floor)).setValue(SOUTH, joins(level, pos.south(), floor))
			.setValue(WEST, joins(level, pos.west(), floor)).setValue(EAST, joins(level, pos.east(), floor));
	}

	/** Whether the puddle ends flush against {@code side}: another puddle as high, a wall, a higher floor, or nothing to lie on. */
	private static boolean joins(BlockGetter level, BlockPos side, int floor) {
		BlockState state = level.getBlockState(side);
		int beside = Puddles.floor(level, side.below());
		return state.getBlock() instanceof PuddleBlock && beside == floor || state.isSolidRender() || beside != floor;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
		BlockPos neighbour, BlockState neighbourState, RandomSource random) {
		if (side == Direction.DOWN && Puddles.floor(level, neighbour) == 0) {
			return Blocks.AIR.defaultBlockState();
		}
		return side.getAxis().isHorizontal() ? this.at(level, pos) : state;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return true;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(NORTH, EAST, SOUTH, WEST, LOW);
	}
}
