package com.jaymospowers.buildblocks.mixin;

import com.jaymospowers.buildblocks.Waterlogging;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(FlowerBlock.class)
abstract class FlowerWaterMixin extends VegetationBlock {
	protected FlowerWaterMixin(Properties properties) {
		super(properties);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		Waterlogging.groundCover(builder);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return Waterlogging.groundWater(this.defaultBlockState(), context.getLevel().getFluidState(context.getClickedPos()));
	}
}
