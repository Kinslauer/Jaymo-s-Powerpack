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
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Withered grass, fern or berry bush, or the hydrangea a withered flower becomes (Soulslike Weaponry's {@code WitheredGrass}
 * and {@code WitheredFlower}). It turns back with the ground under it: into what it was, or the hydrangea into a random
 * flower. The hydrangea wears down the armour of a player in it.
 */
public class WitheredSmallPlantBlock extends VegetationBlock implements WitheredPlant {
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 13, 14);
	/** What it was, or null for a random flower. */
	private final @Nullable Block was;

	public WitheredSmallPlantBlock(BlockBehaviour.Properties properties, @Nullable Block was) {
		super(properties);
		this.was = was;
	}

	@Override
	public void turnBack(ServerLevel level, BlockPos pos) {
		Block into = this.was != null ? this.was : Withering.flower(false, level.getRandom());
		level.setBlockAndUpdate(pos, into.defaultBlockState());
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

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		Vec3 offset = state.getOffset(pos);
		return SHAPE.move(offset.x, offset.y, offset.z);
	}
}
