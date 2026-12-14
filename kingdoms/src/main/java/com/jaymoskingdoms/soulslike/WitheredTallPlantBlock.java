package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Withered tall grass or large fern, or the oleander a withered tall flower becomes (Soulslike Weaponry's
 * {@code WitheredTallGrass} and {@code WitheredTallFlower}). It turns back with the ground under it: into what it was, or
 * the oleander into a random tall flower. The oleander wears down the armour of a player in it.
 */
public class WitheredTallPlantBlock extends DoublePlantBlock implements WitheredPlant {
	/** What it was, or null for a random tall flower. */
	private final @Nullable Block was;

	public WitheredTallPlantBlock(BlockBehaviour.Properties properties, @Nullable Block was) {
		super(properties);
		this.was = was;
	}

	@Override
	public void turnBack(ServerLevel level, BlockPos pos) {
		Block into = this.was != null ? this.was : Withering.flower(true, level.getRandom());
		level.removeBlock(pos.above(), false);
		level.removeBlock(pos, false);
		DoublePlantBlock.placeAt(level, into.defaultBlockState(), pos, Block.UPDATE_CLIENTS);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || state.is(Blocks.NETHERRACK) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)
			|| state.is(Blocks.END_STONE);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		if (this.was == null && entity instanceof LivingEntity living) {
			Withering.wear(level, living);
		}
	}
}
