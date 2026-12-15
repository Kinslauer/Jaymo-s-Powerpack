package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Northland leaves: leaves that show snow on their sides while snow lies on top of them, as upstream's. */
public class SnowyLeavesBlock extends TintedParticleLeavesBlock {
	public static final BooleanProperty SNOWY = NightfallGrassBlock.SNOWY;

	public SnowyLeavesBlock(float particles, BlockBehaviour.Properties properties) {
		super(particles, properties);
		this.registerDefaultState(this.defaultBlockState().setValue(SNOWY, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(SNOWY);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		BlockState next = super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
		return direction == Direction.UP && next.is(this) ? next.setValue(SNOWY, neighbour.is(BlockTags.SNOW)) : next;
	}
}
