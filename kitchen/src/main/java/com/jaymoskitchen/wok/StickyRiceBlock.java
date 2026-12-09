package com.jaymoskitchen.wok;

import com.jaymoskitchen.delight.RiceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sticky rice: planted in a paddy like rice ({@link RiceBlock}), but it is a hungry plant. Halfway up it stalls
 * ({@link #STALL}) and grows no further until it is fed bone meal; grown, it is cut for its grain (no panicles). Mohknee
 * farmers grow it.
 */
public class StickyRiceBlock extends RiceBlock {
	/** The age it waits at for bone meal. */
	public static final int STALL = 3;
	/** One in this many random ticks it grows a stage (rice's pace). */
	private static final int GROWTH = 6;

	public StickyRiceBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected ItemLike getBaseSeedId() {
		return WokBowl.STICKY_RICE;
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return !isMaxAge(state) && getAge(state) != STALL;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (com.jaymoskitchen.season.SeasonalCrops.waits(state, level, pos, random) || !hasSufficientLight(level, pos)) {
			return;
		}
		int age = getAge(state);
		if (!isMaxAge(state) && age != STALL && random.nextInt(GROWTH) == 0) {
			level.setBlock(pos, getStateForAge(age + 1), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		return !isMaxAge(state);
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		int age = getAge(state);
		if (age == STALL) {
			// fed: it starts up again, one stage on
			level.setBlock(pos, getStateForAge(age + 1), Block.UPDATE_CLIENTS);
			return;
		}
		// bone meal never carries it past the stall without stopping there
		level.setBlock(pos, getStateForAge(Math.min(age < STALL ? STALL : getMaxAge(), age + com.jaymoskitchen.farm.SlowFarms.BONE_MEAL_STAGES)), Block.UPDATE_CLIENTS);
	}
}
