package com.jaymoskingdoms.monsters.mire;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The scoop a mire hag ({@link MireHag}) leaves where she gouged a clump of mud out of the bank: a raw, claw-furrowed hollow
 * with a little sludge pooled in it (kingdoms/art/mud_scoop.bbmodel). The bank mends: with water beside it or rain on it, it
 * slowly silts up into mud again ({@link #MEND_CHANCE}), so a hag's bank is never dug out for good. Broken, it gives mud.
 */
public class MudScoopBlock extends Block {
	/** One random tick in this many, if wet, silts it back up into mud. */
	static final int MEND_CHANCE = 12;
	/** It stands lower than a full block: its rim (the model's top is at 11.6 of 16). */
	static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 11.0, 16.0);

	public MudScoopBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(MEND_CHANCE) != 0) {
			return;
		}
		boolean wet = level.isRainingAt(pos.above());
		for (Direction d : Direction.values()) {
			if (!wet && level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) {
				wet = true;
			}
		}
		if (wet) {
			level.setBlockAndUpdate(pos, Blocks.MUD.defaultBlockState());
		}
	}
}
