package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A Starlight ground plant that grows on top of any sturdy block (upstream's always-surviving bush: the Torreya Forest's
 * glowing amaramber grass and its bush).
 */
public class SturdyPlantBlock extends StarlightPlantBlock {
	public SturdyPlantBlock(int height, BlockBehaviour.Properties properties) {
		super(height, false, properties);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || state.isFaceSturdy(level, pos, Direction.UP);
	}
}
