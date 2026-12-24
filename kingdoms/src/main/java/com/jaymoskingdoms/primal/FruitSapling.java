package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A litchi, kiwano or starfruit seed that has come up. It grows into {@link #tree}. */
public class FruitSapling extends FruitPlant {
	private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 10.0, 13.0);
	private final Block tree;

	public FruitSapling(Properties properties, Block tree) {
		super(properties);
		this.tree = tree;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean grows(BlockState state) {
		return true;
	}

	@Override
	protected void grow(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState grown = this.tree.defaultBlockState();
		level.setBlockAndUpdate(pos, grown.trySetValue(FruitTree.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom())));
	}
}
