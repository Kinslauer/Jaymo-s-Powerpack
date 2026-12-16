package com.jaymoskingdoms.starlight;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrowingPlantBodyBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Starlight's plants that hang down and grow longer, as vanilla's weeping vines do (upstream's cave moss, hanging
 * fantagrass and glowing torreya vines): a growing {@link Head} at the tip over a {@link Body} of stems. One that hangs from
 * leaves too says so with {@code onLeaves}. The torreya vines' stem shows its top piece differently: that one is a
 * {@link TopBody}.
 */
public final class HangingPlantBlock {
	/** Upstream's wide outline (the moss and the fantagrass) and its thin one (the torreya vines). */
	public static final VoxelShape WIDE = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 16.0D, 15.0D), THIN = Block.box(6.0D, 0.0D, 6.0D, 10.0D, 16.0D, 10.0D);
	/** Whether a stem is the top piece, the one hanging from the block above. */
	public static final BooleanProperty TOP = BooleanProperty.create("top");

	private HangingPlantBlock() {
	}

	private static boolean hangsFrom(boolean onLeaves, LevelReader level, BlockPos pos) {
		return onLeaves && level.getBlockState(pos.above()).is(BlockTags.LEAVES);
	}

	/** The stem's top piece is the one whose block above isn't more of the same stem. */
	private static BlockState top(BlockState state, LevelReader level, BlockPos pos) {
		return state.hasProperty(TOP) ? state.setValue(TOP, !level.getBlockState(pos.above()).is(state.getBlock())) : state;
	}

	/** The growing tip. */
	public static class Head extends GrowingPlantHeadBlock {
		private final Supplier<Block> body;
		private final boolean onLeaves;

		public Head(VoxelShape shape, double growth, boolean onLeaves, Supplier<Block> body, BlockBehaviour.Properties properties) {
			super(properties, Direction.DOWN, shape, false, growth);
			this.body = body;
			this.onLeaves = onLeaves;
		}

		@Override
		protected int getBlocksToGrowWhenBonemealed(RandomSource random) {
			return 1;
		}

		@Override
		protected boolean canGrowInto(BlockState state) {
			return state.isAir();
		}

		@Override
		protected Block getBodyBlock() {
			return this.body.get();
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return super.canSurvive(state, level, pos) || hangsFrom(this.onLeaves, level, pos);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			// (when the tip grows, it turns into a stem here)
			return top(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
		}
	}

	/** The stem. */
	public static class Body extends GrowingPlantBodyBlock {
		private final Supplier<Block> head;
		private final boolean onLeaves;

		public Body(VoxelShape shape, boolean onLeaves, Supplier<Block> head, BlockBehaviour.Properties properties) {
			super(properties, Direction.DOWN, shape, false);
			this.head = head;
			this.onLeaves = onLeaves;
		}

		@Override
		protected GrowingPlantHeadBlock getHeadBlock() {
			return (GrowingPlantHeadBlock) this.head.get();
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return super.canSurvive(state, level, pos) || hangsFrom(this.onLeaves, level, pos);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			return top(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
		}
	}

	/** A stem whose top piece looks different (the torreya vines'). */
	public static class TopBody extends Body {
		public TopBody(VoxelShape shape, boolean onLeaves, Supplier<Block> head, BlockBehaviour.Properties properties) {
			super(shape, onLeaves, head, properties);
			this.registerDefaultState(this.defaultBlockState().setValue(TOP, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(TOP);
		}
	}
}
