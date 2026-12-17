package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The eternal and haze ice lanterns: lanterns, standing or hung, with upstream's own outlines (the eternal ice lantern a
 * slim post, the haze ice lantern a flat dish).
 */
public final class IceLanternBlock extends LanternBlock {
	/** The eternal ice lantern's outline, the same standing and hung. */
	public static final VoxelShape ETERNAL = Block.box(6, 0, 6, 10, 10, 10);
	/** The haze ice lantern's outlines, standing and hung. */
	public static final VoxelShape HAZE = Block.box(3, 0, 3, 13, 6, 13), HAZE_HANGING = Block.box(3, 4, 3, 13, 10, 13);
	private final VoxelShape standing, hanging;

	public IceLanternBlock(VoxelShape standing, VoxelShape hanging, Properties properties) {
		super(properties);
		this.standing = standing;
		this.hanging = hanging;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(HANGING) ? this.hanging : this.standing;
	}
}
