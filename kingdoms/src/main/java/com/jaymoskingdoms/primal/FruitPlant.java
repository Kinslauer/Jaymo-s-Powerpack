package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One of the odd fruits, growing: a step in its own time in the light, and faster on tilled ground (Primal's odds). */
abstract class FruitPlant extends VegetationBlock implements BonemealableBlock {
	static final int LIGHT = 9, GROWS = 5, TILLED = 3;

	protected FruitPlant(Properties properties) {
		super(properties);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return state.is(OddFruits.GROUND);
	}

	/** Whether there's a step left for it. */
	protected abstract boolean grows(BlockState state);

	protected abstract void grow(ServerLevel level, BlockPos pos, BlockState state);

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return this.grows(state);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(GROWS) == 0 && level.getRawBrightness(pos, 0) >= LIGHT || random.nextInt(TILLED) == 0 && level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
			this.grow(level, pos, state);
		}
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		return this.grows(state);
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		this.grow(level, pos, state);
	}
}
