package com.jaymoskingdoms.bomd;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Bramble Wall (Bosses of Mass Destruction's {@code VineWallBlock}; LGPL-3.0, miyo6032): a pane of thorned bramble the
 * Void Blossom grows round the healing blossoms it guards. When the blossom it guards is broken it withers away, top
 * first, dropping nothing.
 */
public final class VineWallBlock extends IronBarsBlock {
	public VineWallBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.destroyBlock(pos, false);
	}
}
