package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A flower of the Crystallized Desert (upstream's desert flower: the amethysias and the crystalfleurs): as a vanilla flower,
 * and it also takes sand, the Starlight's stone and the starlight crystal blocks.
 */
public class DesertFlowerBlock extends FlowerBlock {
	public DesertFlowerBlock(Holder<MobEffect> stew, float seconds, BlockBehaviour.Properties properties) {
		super(stew, seconds, properties);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || state.is(BlockTags.SAND) || state.is(Starlight.BASE_STONE)
			|| state.is(Starlight.RED_STARLIGHT_CRYSTAL_BLOCK) || state.is(Starlight.BLUE_STARLIGHT_CRYSTAL_BLOCK);
	}
}
