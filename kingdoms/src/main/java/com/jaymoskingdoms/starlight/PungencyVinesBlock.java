package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Pungency fruit vines, as upstream's: a crop of low creeping vines that bears pungency fruit when grown. Planted from its
 * seeds on farmland; the swamp grows it wild on its mud and stone too.
 */
public class PungencyVinesBlock extends CropBlock {
	/** The vines' outline: 2 pixels high when sown, one more each age, as upstream. */
	private static final VoxelShape[] SHAPES = new VoxelShape[MAX_AGE + 1];

	static {
		for (int age = 0; age <= MAX_AGE; age++) {
			SHAPES[age] = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 2 + age, 16.0D);
		}
	}

	public PungencyVinesBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || state.is(Starlight.BASE_STONE) || state.is(BlockTags.DIRT);
	}

	@Override
	protected ItemLike getBaseSeedId() {
		return Starlight.PUNGENCY_FRUIT_SEEDS;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES[state.getValue(AGE)];
	}
}
