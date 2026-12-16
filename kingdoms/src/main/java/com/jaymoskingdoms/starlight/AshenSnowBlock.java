package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ashen snow, the grey drifts on the cave floors under the permafrost: snow layers that you wade through and that never
 * melt, as upstream (its puffs of ash underfoot are a client particle not ported yet).
 */
public final class AshenSnowBlock extends SnowLayerBlock {
	public AshenSnowBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		// (ashen snow doesn't melt)
	}
}
