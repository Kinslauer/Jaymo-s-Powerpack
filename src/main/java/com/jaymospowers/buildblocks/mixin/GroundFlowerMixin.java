package com.jaymospowers.buildblocks.mixin;

import com.jaymospowers.buildblocks.Waterlogging;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;

/** Keep flowers rooted while water passes through their space. */
@Mixin({FlowerBlock.class, FlowerBedBlock.class})
abstract class GroundFlowerMixin extends VegetationBlock implements SimpleWaterloggedBlock {
	protected GroundFlowerMixin(Properties properties) {
		super(properties);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return Waterlogging.fluid(state, super.getFluidState(state));
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		Waterlogging.tick(state, level, ticks, pos);
		return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
	}
}
