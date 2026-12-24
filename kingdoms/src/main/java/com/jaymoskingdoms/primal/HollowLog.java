package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

/** Primal's hollow log: a trunk with a hole in one side, where up to three log snakes sleep the day ({@link HollowLogs}). */
public class HollowLog extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
	/** Twice as hard as a sound one (Primal's). */
	static final float HARD = 4.0F;

	public HollowLog(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(AXIS, Direction.Axis.Y).setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, AXIS);
	}

	/** Which side its hole is on, as its model lies. */
	static Direction hole(BlockState state) {
		Direction facing = state.getValue(FACING);
		if (state.getValue(AXIS) == Direction.Axis.Y) {
			return facing;
		}
		return switch (facing) {
			case NORTH -> Direction.UP;
			case SOUTH -> Direction.DOWN;
			case WEST -> state.getValue(AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
			default -> state.getValue(AXIS) == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
		};
	}

	/** Its hole is toward whoever sets it down; on its side, up or down by where they clicked, or toward them from beside it. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction facing = context.getHorizontalDirection().getOpposite();
		Direction.Axis axis = context.getClickedFace().getAxis();
		Direction flat = context.getClickLocation().y - context.getClickedPos().getY() > 0.5 ? Direction.SOUTH : Direction.NORTH;
		if (axis == Direction.Axis.X) {
			facing = facing == Direction.SOUTH ? Direction.EAST : facing == Direction.NORTH ? Direction.WEST : flat;
		} else if (axis == Direction.Axis.Z && facing.getAxis() == Direction.Axis.Z) {
			facing = flat;
		}
		return this.defaultBlockState().setValue(FACING, facing).setValue(AXIS, axis);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new HollowLogEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, HollowLogs.ENTITY, HollowLogEntity::tick);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		Direction.Axis axis = state.getValue(AXIS);
		if (axis == Direction.Axis.Y) {
			return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
		}
		Direction hole = rotation.rotate(hole(state));
		boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
		Direction.Axis now = !turned ? axis : axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		return lying(state.setValue(AXIS, now), hole);
	}

	/** {@code state}, on its side, with its hole toward {@code hole}. */
	private static BlockState lying(BlockState state, Direction hole) {
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			if (hole(state.setValue(FACING, facing)) == hole) {
				return state.setValue(FACING, facing);
			}
		}
		return state;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		if (state.getValue(AXIS) != Direction.Axis.Y) {
			return lying(state, mirror.mirror(hole(state)));
		}
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
	}
}
