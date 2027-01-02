package com.jaymoskingdoms.blossomland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Small things for the fishing villages, to dress the shore (Andy's pick fg-nets, from Feudal Chronicles' basket, fishing
 * net and boiling pot, with their models and art, by {@code tools/feudal_shore.py}): baskets that stack four to a block, a
 * fishing net two blocks tall to hang out, and a boiling pot, a smoker underneath that cooks fish and meat standing on the
 * ground or hung from a beam. The fishery ({@code JobHalls.fishery}) hangs a net on its rack and keeps baskets and a pot.
 */
public final class ShoreThings {
	public static Block BASKET, FISHING_NET, BOILING_POT;

	private ShoreThings() {
	}

	static void register() {
		BASKET = BlossomBlocks.block("basket", new Basket(BlossomBlocks.props("basket").mapColor(MapColor.COLOR_BROWN).strength(0.5F)
			.sound(SoundType.BAMBOO_WOOD).noOcclusion().ignitedByLava().pushReaction(PushReaction.POPPED)), BlossomBlocks.THATCH_BURN,
			BlossomBlocks.THATCH_SPREAD);
		FISHING_NET = BlossomBlocks.block("fishing_net", new FishingNet(BlossomBlocks.props("fishing_net").mapColor(MapColor.WOOL).strength(0.3F)
			.sound(SoundType.WOOL).noOcclusion().ignitedByLava().pushReaction(PushReaction.POPPED)), BlossomBlocks.PAPER_BURN,
			BlossomBlocks.PAPER_SPREAD);
		BOILING_POT = BlossomBlocks.block("boiling_pot", new BoilingPot(BlossomBlocks.copy("boiling_pot", Blocks.SMOKER).mapColor(MapColor.METAL)
			.sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.POPPED)), 0, 0);
		BlockEntityTypes.SMOKER.addValidBlock(BOILING_POT);
	}

	/** One to four baskets on a block: a basket in hand on one adds another, as candles do. */
	public static final class Basket extends Block {
		public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 4);
		/** Each stack's outline is its model's, in the block. */
		private static final VoxelShape[] SHAPES = {box(4.5, 0, 4.5, 11.75, 5, 11.5), box(0, 0, 2.5, 14.75, 6, 16), box(1, 0, 0.5, 13, 6, 16),
			box(0, 0, 0, 16, 14, 16)};

		Basket(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(COUNT, 1));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(COUNT);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPES[state.getValue(COUNT) - 1];
		}

		@Override
		protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
			return !context.isSecondaryUseActive() && context.getItemInHand().is(this.asItem()) && state.getValue(COUNT) < 4 || super.canBeReplaced(state, context);
		}

		@Override
		public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockState there = context.getLevel().getBlockState(context.getClickedPos());
			return there.is(this) ? there.setValue(COUNT, Math.min(4, there.getValue(COUNT) + 1)) : this.defaultBlockState();
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos fromPos,
			BlockState fromState, RandomSource random) {
			return from == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, level, ticks, pos, from, fromPos, fromState, random);
		}
	}

	/**
	 * A fishing net hung out to dry, two blocks tall: a thin sheet across the way you face. Placing it hangs the top half too
	 * (it needs the room); breaking either half takes the whole net, which drops once.
	 */
	public static final class FishingNet extends Block {
		public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
		public static final BooleanProperty UPPER = BooleanProperty.create("upper");
		/** Its sheet, by the axis it faces along (its model's, turned). */
		private static final VoxelShape ALONG_X = box(0, 0, 7, 16, 16, 9), ALONG_Z = box(7, 0, 0, 9, 16, 16);

		FishingNet(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(UPPER, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, UPPER);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return state.getValue(FACING).getAxis() == Direction.Axis.X ? ALONG_X : ALONG_Z;
		}

		@Override
		public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockPos pos = context.getClickedPos();
			if (pos.getY() >= context.getLevel().getMaxY() || !context.getLevel().getBlockState(pos.above()).canBeReplaced(context)) {
				return null;
			}
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getClockWise());
		}

		@Override
		protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
			super.onPlace(state, level, pos, old, moved);
			if (!level.isClientSide() && !state.getValue(UPPER) && level.getBlockState(pos.above()).canBeReplaced()) {
				level.setBlock(pos.above(), state.setValue(UPPER, true), Block.UPDATE_ALL);
			}
		}

		@Override
		protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
			BlockPos other = state.getValue(UPPER) ? pos.below() : pos.above();
			BlockState there = level.getBlockState(other);
			if (there.is(this) && there.getValue(UPPER) != state.getValue(UPPER)) {
				level.removeBlock(other, false);
			}
			super.affectNeighborsAfterRemoval(state, level, pos, moved);
		}

		@Override
		protected BlockState rotate(BlockState state, Rotation rotation) {
			return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
		}

		@Override
		protected BlockState mirror(BlockState state, Mirror mirror) {
			return state.rotate(mirror.getRotation(state.getValue(FACING)));
		}

		@Override
		protected boolean isPathfindable(BlockState state, PathComputationType type) {
			return false;
		}
	}

	/**
	 * A boiling pot: a smoker underneath (its screen, fuel and recipes; it cooks fish and meat), an iron pot on legs, or hung
	 * from the block above when it's put on that block's underside. It falls off if what holds it goes.
	 */
	public static final class BoilingPot extends SmokerBlock {
		public static final BooleanProperty HANGING = BlockStateProperties.HANGING;
		private static final VoxelShape STANDING = box(2, 0, 2, 14, 14, 14), HUNG = box(3, 3, 3, 13, 16, 13);

		BoilingPot(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(HANGING, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			super.createBlockStateDefinition(builder);
			builder.add(HANGING);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return state.getValue(HANGING) ? HUNG : STANDING;
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockPos pos = context.getClickedPos();
			boolean hung = context.getClickedFace() == Direction.DOWN && Block.canSupportCenter(context.getLevel(), pos.above(), Direction.DOWN);
			BlockState state = super.getStateForPlacement(context).setValue(HANGING, hung);
			return state.canSurvive(context.getLevel(), pos) ? state : null;
		}

		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			return state.getValue(HANGING) ? Block.canSupportCenter(level, pos.above(), Direction.DOWN) : Block.canSupportCenter(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction from, BlockPos fromPos,
			BlockState fromState, RandomSource random) {
			return from.getAxis() == Direction.Axis.Y && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, level, ticks, pos, from, fromPos, fromState, random);
		}
	}
}
