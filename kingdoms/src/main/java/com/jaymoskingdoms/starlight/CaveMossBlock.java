package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Upstream's cave moss block: moss that, lying on a full block, shows its fringe hanging over the edges (the {@code bottom}
 * look). {@link Carpet} is its carpet, which does the same.
 */
public class CaveMossBlock extends Block {
	public static final BooleanProperty BOTTOM = BooleanProperty.create("bottom");

	public CaveMossBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(BOTTOM, false));
	}

	/** The fringe shows on a block that is sturdy on all four sides and isn't cave moss. */
	static boolean bottom(BlockGetter level, BlockPos pos) {
		BlockPos below = pos.below();
		BlockState under = level.getBlockState(below);
		if (under.getBlock() instanceof CaveMossBlock || under.getBlock() instanceof Carpet) {
			return false;
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (!under.isFaceSturdy(level, below, side)) {
				return false;
			}
		}
		return true;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BOTTOM);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(BOTTOM, bottom(context.getLevel(), context.getClickedPos()));
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		return state.setValue(BOTTOM, bottom(level, pos));
	}

	/** The cave moss carpet. */
	public static class Carpet extends CarpetBlock {
		public Carpet(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(BOTTOM, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(BOTTOM);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockState state = super.getStateForPlacement(context);
			return state == null ? null : state.setValue(BOTTOM, bottom(context.getLevel(), context.getClickedPos()));
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			BlockState out = super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
			return out.is(this) ? out.setValue(BOTTOM, bottom(level, pos)) : out;
		}
	}
}
