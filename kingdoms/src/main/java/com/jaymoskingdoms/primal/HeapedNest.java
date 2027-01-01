package com.jaymoskingdoms.primal;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Primal's nest as a block: sticks heaped a quarter high, with a rim on each side but where it joins another of its kind or a wall. */
public abstract class HeapedNest extends Block {
	static final Map<Direction, BooleanProperty> SIDES = Map.of(Direction.NORTH, PipeBlock.NORTH, Direction.EAST, PipeBlock.EAST,
		Direction.SOUTH, PipeBlock.SOUTH, Direction.WEST, PipeBlock.WEST);
	/** How deep it is (blocks). */
	static final double DEEP = 0.25;
	protected static final VoxelShape EMPTY = Block.box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);

	protected HeapedNest(Properties properties) {
		super(properties);
	}

	/** Any state of it, with its rim all round. */
	protected BlockState rimmed() {
		BlockState state = this.stateDefinition.any();
		for (BooleanProperty side : SIDES.values()) {
			state = state.setValue(side, true);
		}
		return state;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
	}

	private static boolean rim(LevelReader level, BlockPos pos, Direction d, Block nest) {
		BlockPos beside = pos.relative(d);
		BlockState there = level.getBlockState(beside);
		return !there.is(nest) && !there.isFaceSturdy(level, beside, d.getOpposite());
	}

	/** {@code nest} with its rims as they stand at {@code at}. */
	protected static BlockState sides(LevelReader level, BlockPos at, BlockState nest) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			nest = nest.setValue(SIDES.get(d), rim(level, at, d, nest.getBlock()));
		}
		return nest;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return sides(context.getLevel(), context.getClickedPos(), this.defaultBlockState());
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos under = pos.below();
		BlockState on = level.getBlockState(under);
		return on.isFaceSturdy(level, under, Direction.UP, SupportType.CENTER) || on.is(net.minecraft.tags.BlockTags.LEAVES);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbour,
		BlockState neighbourState, RandomSource random) {
		if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return direction.getAxis().isHorizontal() ? state.setValue(SIDES.get(direction), rim(level, pos, direction, this)) : state;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		BlockState out = state;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			out = out.setValue(SIDES.get(rotation.rotate(d)), state.getValue(SIDES.get(d)));
		}
		return out;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		BlockState out = state;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			out = out.setValue(SIDES.get(mirror.mirror(d)), state.getValue(SIDES.get(d)));
		}
		return out;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return EMPTY;
	}
}
