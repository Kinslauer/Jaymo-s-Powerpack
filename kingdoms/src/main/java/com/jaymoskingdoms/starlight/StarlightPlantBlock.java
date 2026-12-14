package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Starlight ground plant (upstream's short bush: the sprouts, grasses, bushes and buds): a low plant with an outline
 * {@code height} pixels tall, on the ground vanilla plants take (nightfall grass and dirt are in the dirt tag). One that
 * also grows on sand and the Starlight's stone (upstream's desert bush, the mauve fern) says so with {@code bare}.
 */
public class StarlightPlantBlock extends VegetationBlock {
	/** Upstream's default outline height, in pixels. */
	public static final int LOW = 3;
	private final VoxelShape shape;
	private final boolean bare;

	public StarlightPlantBlock(int height, boolean bare, BlockBehaviour.Properties properties) {
		super(properties);
		this.shape = Block.box(2.0D, 0.0D, 2.0D, 14.0D, height, 14.0D);
		this.bare = bare;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shape;
	}

	@Override
	protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
		return super.mayPlaceOn(state, level, pos) || this.bare && (state.is(BlockTags.SAND) || state.is(Starlight.BASE_STONE));
	}
}
