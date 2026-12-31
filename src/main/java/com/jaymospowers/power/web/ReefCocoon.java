package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A cocoon of the black with somebody in it, two blocks high and open at the face ({@link ShellNest}). It can be cut open, slowly; with the
 * white's light round you ({@link WhiteCapsule}) it opens at a touch. Whoever's in it is free the moment it's gone.
 */
public final class ReefCocoon extends Block {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);

	public static Block COCOON;

	private ReefCocoon(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("reef_cocoon"));
		COCOON = Registry.register(BuiltInRegistries.BLOCK, key, new ReefCocoon(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(6.0F, 1200.0F)
			.noOcclusion().noLootTable().sound(SoundType.HONEY_BLOCK).setId(key)));
	}

	/** Puts one up at {@code foot}, open toward {@code facing}. */
	static void put(ServerLevel level, BlockPos foot, Direction facing) {
		BlockState lower = COCOON.defaultBlockState().setValue(FACING, facing);
		level.setBlock(foot, lower, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		level.setBlock(foot.above(), lower.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** Takes the one at {@code foot} away, if it's there. */
	static void clear(ServerLevel level, BlockPos foot) {
		for (BlockPos at : new BlockPos[] {foot.above(), foot}) {
			if (level.getBlockState(at).is(COCOON)) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	/** Half of one never stands alone. */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		DoubleBlockHalf half = state.getValue(HALF);
		if (direction.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (direction == Direction.UP) && !(neighbour.is(this) && neighbour.getValue(HALF) != half)) {
			return Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
		opens(level, pos, player);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		return opens(level, pos, player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
	}

	private static boolean opens(Level level, BlockPos pos, Player player) {
		if (!WhiteCapsule.on(player)) {
			return false;
		}
		if (level instanceof ServerLevel server) {
			server.destroyBlock(pos, false, player);
		}
		return true;
	}
}
