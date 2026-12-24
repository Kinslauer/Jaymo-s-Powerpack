package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An antler set down (Primal's): lying on the ground, one or a pair (a second one in the hand joins the first), or fixed to
 * a wall. Which antler of the pair it is follows which side of the block you point at.
 */
public class AntlerBlock extends HorizontalDirectionalBlock {
	public static final BooleanProperty ATTACHED = BlockStateProperties.ATTACHED;
	public static final BooleanProperty RIGHT = BooleanProperty.create("right"), DOUBLE = BooleanProperty.create("double");

	private static final VoxelShape PAIR = Block.box(0.0, 0.0, 5.5, 16.0, 9.0, 10.5);
	private static final VoxelShape WALL_LEFT = Block.box(0.0, 4.0, 5.5, 12.0, 13.0, 10.5), WALL_RIGHT = Block.box(4.0, 4.0, 5.5, 16.0, 13.0, 10.5);
	private static final VoxelShape LEFT_ONE = Block.box(0.0, 0.0, 5.5, 9.0, 9.0, 10.5), RIGHT_ONE = Block.box(7.0, 0.0, 5.5, 16.0, 9.0, 10.5);

	private final java.util.function.Function<BlockState, VoxelShape> shapes;

	public AntlerBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ATTACHED, false).setValue(RIGHT, false)
			.setValue(DOUBLE, false));
		this.shapes = this.getShapeForEachState(state -> {
			boolean right = state.getValue(RIGHT);
			VoxelShape north = state.getValue(DOUBLE) ? PAIR : state.getValue(ATTACHED) ? right ? WALL_RIGHT : WALL_LEFT : right ? RIGHT_ONE : LEFT_ONE;
			return Shapes.rotateHorizontal(north).get(state.getValue(FACING));
		});
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, ATTACHED, RIGHT, DOUBLE);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes.apply(state);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		BlockState there = context.getLevel().getBlockState(pos);
		if (there.is(this)) {
			return there.setValue(DOUBLE, true);
		}
		boolean lowX = context.getClickLocation().x - pos.getX() <= 0.5, lowZ = context.getClickLocation().z - pos.getZ() <= 0.5;
		boolean right = switch (context.getHorizontalDirection()) {
			case NORTH -> lowX;
			case SOUTH -> !lowX;
			case EAST -> lowZ;
			case WEST -> !lowZ;
			default -> false;
		};
		Direction face = context.getClickedFace();
		boolean wall = face.getAxis().isHorizontal();
		Direction facing = !wall ? context.getHorizontalDirection().getOpposite() : right ? face.getClockWise() : face.getCounterClockWise();
		BlockState state = this.defaultBlockState().setValue(FACING, facing).setValue(RIGHT, right).setValue(ATTACHED, wall);
		return state.canSurvive(context.getLevel(), pos) ? state : null;
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
		return !context.isSecondaryUseActive() && context.getItemInHand().is(this.asItem()) && !state.getValue(DOUBLE) && !state.getValue(ATTACHED)
			|| super.canBeReplaced(state, context);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		if (state.getValue(ATTACHED)) {
			Direction toWall = state.getValue(RIGHT) ? facing.getClockWise() : facing.getCounterClockWise();
			BlockPos wall = pos.relative(toWall);
			BlockState on = level.getBlockState(wall);
			return on.isFaceSturdy(level, wall, toWall.getOpposite(), SupportType.CENTER) || on.is(BlockTags.LEAVES);
		}
		BlockPos under = pos.below();
		BlockState on = level.getBlockState(under);
		return on.isFaceSturdy(level, under, Direction.UP, SupportType.CENTER) || on.is(BlockTags.LEAVES);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbour,
		BlockState neighbourState, RandomSource random) {
		return state.canSurvive(level, pos) ? super.updateShape(state, level, ticks, pos, direction, neighbour, neighbourState, random)
			: Blocks.AIR.defaultBlockState();
	}
}
