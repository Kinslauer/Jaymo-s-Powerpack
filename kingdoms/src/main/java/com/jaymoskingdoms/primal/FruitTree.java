package com.jaymoskingdoms.primal;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Primal's little litchi or starfruit tree: one block high when young (age 0), then two, then with a few fruits, then full of them. */
public class FruitTree extends FruitPlant {
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final IntegerProperty AGE = BlockStateProperties.AGE_3;
	static final int BARE = 1, SOME = 2, FULL = 3;
	private static final VoxelShape YOUNG = Shapes.or(Block.box(7.0, 0.0, 7.0, 9.0, 9.0, 9.0), Block.box(3.0, 7.0, 3.0, 13.0, 14.0, 13.0)),
		TRUNK = Block.box(6.5, 0.0, 6.5, 9.5, 16.0, 9.5);
	private final Supplier<Item> fruit, seeds;

	public FruitTree(Properties properties, Supplier<Item> fruit, Supplier<Item> seeds) {
		super(properties);
		this.fruit = fruit;
		this.seeds = seeds;
		this.registerDefaultState(this.stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(AGE, 0).setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HALF, AGE, FACING);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
		return new ItemStack(this.seeds.get());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
			return Shapes.block();
		}
		return state.getValue(AGE) == 0 ? YOUNG : TRUNK;
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return state.is(this) || super.mayPlaceOn(state, level, pos);
	}

	/** Both halves keep the same age, and neither stands without the other. */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos,
		BlockState neighbour, RandomSource random) {
		Direction other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
		if (direction == other && state.getValue(AGE) > 0) {
			return neighbour.is(this) && neighbour.getValue(AGE) > 0 ? state.setValue(AGE, neighbour.getValue(AGE)) : Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected boolean grows(BlockState state) {
		return state.getValue(AGE) < FULL;
	}

	@Override
	protected void grow(ServerLevel level, BlockPos pos, BlockState state) {
		int age = state.getValue(AGE);
		if (age > 0) {
			level.setBlockAndUpdate(pos, state.setValue(AGE, Math.min(FULL, age + 1)));
		} else if (level.getBlockState(pos.above()).isAir()) {
			BlockState tall = state.setValue(AGE, BARE);
			level.setBlock(pos, tall, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			level.setBlockAndUpdate(pos.above(), tall.setValue(HALF, DoubleBlockHalf.UPPER));
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		int age = state.getValue(AGE);
		if (age < SOME) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			popResource(server, pos, new ItemStack(this.fruit.get(), 1 + server.getRandom().nextInt(2) + (age == FULL ? 1 : 0)));
			server.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.8F + server.getRandom().nextFloat() * 0.4F);
			BlockState bare = state.setValue(AGE, BARE);
			server.setBlockAndUpdate(pos, bare);
			server.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, bare));
		}
		return InteractionResult.SUCCESS;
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
