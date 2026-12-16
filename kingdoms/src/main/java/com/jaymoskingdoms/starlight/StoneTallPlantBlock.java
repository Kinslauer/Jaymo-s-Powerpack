package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A two-block-tall plant that also grows on the Starlight's stone (upstream's double plant on stone: the twilvewyrm herb and
 * the stellafly and glimmerfly bushes of the crystal caves).
 */
public class StoneTallPlantBlock extends DoublePlantBlock {
	public StoneTallPlantBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || state.is(Starlight.BASE_STONE);
	}
}
