package com.jaymoskingdoms.primal;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Primal's kiwano: it fills its block when it's ripe, is broken for its fruit, and comes up again from the root. */
public class KiwanoBush extends FruitPlant {
	public static final IntegerProperty AGE = BlockStateProperties.AGE_1;
	private static final VoxelShape YOUNG = Block.box(1.0, 0.0, 1.0, 15.0, 10.0, 15.0);
	private final Supplier<Block> sapling;

	public KiwanoBush(Properties properties, Supplier<Block> sapling) {
		super(properties);
		this.sapling = sapling;
		this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
		return new ItemStack(this.sapling.get());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AGE) == 0 ? YOUNG : Shapes.block();
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AGE) == 0 ? Shapes.empty() : Shapes.block();
	}

	@Override
	protected boolean grows(BlockState state) {
		return state.getValue(AGE) == 0;
	}

	@Override
	protected void grow(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlockAndUpdate(pos, state.setValue(AGE, 1));
	}

	@Override
	protected void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool, boolean experience) {
		super.spawnAfterBreak(state, level, pos, tool, experience);
		if (state.getValue(AGE) == 0) {
			return;
		}
		BlockState again = this.sapling.get().defaultBlockState();
		if (level.getBlockState(pos).isAir() && again.canSurvive(level, pos)) {
			level.setBlockAndUpdate(pos, again);
		} else {
			popResource(level, pos, new ItemStack(this.sapling.get()));
		}
	}
}
