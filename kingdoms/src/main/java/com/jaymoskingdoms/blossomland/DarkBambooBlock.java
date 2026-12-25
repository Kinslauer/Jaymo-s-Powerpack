package com.jaymoskingdoms.blossomland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Dark bamboo of Mohknee's damp valleys (ck-4): a dark-caned bamboo stalk that grows in dense thickets up to
 * {@link #MAX_HEIGHT} blocks tall, carrying small or large dark leaves near its crown.
 */
public final class DarkBambooBlock extends Block implements BonemealableBlock {
	public static final EnumProperty<BambooLeaves> LEAVES = BlockStateProperties.BAMBOO_LEAVES;
	private static final VoxelShape SHAPE = Block.box(6.5, 0.0, 6.5, 9.5, 16.0, 9.5);
	private static final int MAX_HEIGHT = 14;

	public DarkBambooBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(LEAVES, BambooLeaves.NONE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LEAVES);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		BlockState below = context.getLevel().getBlockState(pos.below());
		if (below.is(this)) {
			return this.defaultBlockState().setValue(LEAVES, BambooLeaves.SMALL);
		}
		return this.defaultBlockState();
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.is(this) || below.is(BlockTags.DIRT) || below.is(Blocks.SAND) || below.is(Blocks.GRAVEL);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		if (!this.canSurvive(state, level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		if (direction == Direction.UP && neighbour.is(this) && state.getValue(LEAVES) == BambooLeaves.LARGE) {
			return state.setValue(LEAVES, BambooLeaves.SMALL);
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) == 0 && level.isEmptyBlock(pos.above()) && level.getRawBrightness(pos.above(), 0) >= 9) {
			if (this.stalkHeightBelow(level, pos) < MAX_HEIGHT) {
				this.growOne(level, pos);
			}
		}
	}

	private int stalkHeightBelow(BlockGetter level, BlockPos pos) {
		int h = 1;
		while (h < MAX_HEIGHT && level.getBlockState(pos.below(h)).is(this)) {
			h++;
		}
		return h;
	}

	private int stalkHeightAbove(BlockGetter level, BlockPos pos) {
		int h = 0;
		while (h < MAX_HEIGHT && level.getBlockState(pos.above(h + 1)).is(this)) {
			h++;
		}
		return h;
	}

	private void growOne(Level level, BlockPos top) {
		int h = this.stalkHeightBelow(level, top);
		BambooLeaves crown = h >= 3 ? BambooLeaves.LARGE : BambooLeaves.SMALL;
		level.setBlock(top.above(), this.defaultBlockState().setValue(LEAVES, crown), Block.UPDATE_ALL);
		if (h >= 2) {
			level.setBlock(top, this.defaultBlockState().setValue(LEAVES, BambooLeaves.SMALL), Block.UPDATE_CLIENTS);
		}
		if (h >= 3 && level.getBlockState(top.below()).is(this)) {
			level.setBlock(top.below(), this.defaultBlockState().setValue(LEAVES, BambooLeaves.NONE), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		int above = this.stalkHeightAbove(level, pos);
		int below = this.stalkHeightBelow(level, pos);
		return above + below < MAX_HEIGHT && level.isEmptyBlock(pos.above(above + 1));
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		int above = this.stalkHeightAbove(level, pos);
		BlockPos top = pos.above(above);
		int steps = 1 + random.nextInt(2);
		for (int i = 0; i < steps; i++) {
			if (!level.isEmptyBlock(top.above()) || this.stalkHeightBelow(level, top) >= MAX_HEIGHT) {
				break;
			}
			this.growOne(level, top);
			top = top.above();
		}
	}
}
