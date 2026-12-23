package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Primal's dreamcatcher: antlers bound in a hoop with a web in it, two blocks tall, on a wall or hung from a ceiling. It
 * strikes phantoms that come near ({@link DreamcatcherEntity}) and shivers when a monster is about.
 */
public class DreamcatcherBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final BooleanProperty HANGING = BlockStateProperties.HANGING;
	public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;
	private static final VoxelShape HUNG = Block.box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0), ON_WALL = Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 2.0);

	private final java.util.function.Function<BlockState, VoxelShape> shapes;

	public DreamcatcherBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HANGING, false).setValue(HALF, Half.TOP));
		this.shapes = this.getShapeForEachState(state -> Shapes.rotateHorizontal(state.getValue(HANGING) ? HUNG : ON_WALL).get(state.getValue(FACING)));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HANGING, HALF);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(HALF) == Half.TOP ? new DreamcatcherEntity(pos, state) : null;
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? createTickerHelper(type, PrimalDeer.DREAMCATCHER_ENTITY, DreamcatcherEntity::clientTick)
			: createTickerHelper(type, PrimalDeer.DREAMCATCHER_ENTITY, DreamcatcherEntity::serverTick);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction face = context.getClickedFace();
		// (it faces the wall it hangs on)
		BlockState state = this.defaultBlockState().setValue(HANGING, face == Direction.DOWN)
			.setValue(FACING, face.getAxis().isHorizontal() ? face.getOpposite() : context.getHorizontalDirection());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		level.setBlock(pos.below(), state.setValue(HALF, Half.BOTTOM), Block.UPDATE_ALL);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		if (state.getValue(HALF) == Half.BOTTOM) {
			BlockState over = level.getBlockState(pos.above());
			return over.is(this) && over.getValue(HALF) == Half.TOP;
		}
		BlockState under = level.getBlockState(pos.below());
		if (!under.isAir() && !(under.is(this) && under.getValue(HALF) == Half.BOTTOM)) {
			return false;
		}
		if (state.getValue(HANGING)) {
			return Block.canSupportCenter(level, pos.above(), Direction.DOWN);
		}
		Direction wall = state.getValue(FACING);
		BlockPos on = pos.relative(wall);
		return level.getBlockState(on).isFaceSturdy(level, on, wall.getOpposite(), SupportType.FULL);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbour,
		BlockState neighbourState, RandomSource random) {
		boolean gone = state.getValue(HALF) == Half.TOP && direction == Direction.DOWN && !neighbourState.is(this);
		return gone || !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
			: super.updateShape(state, level, ticks, pos, direction, neighbour, neighbourState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes.apply(state);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}
}
