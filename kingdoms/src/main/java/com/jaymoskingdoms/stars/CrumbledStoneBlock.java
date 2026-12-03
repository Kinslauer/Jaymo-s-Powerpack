package com.jaymoskingdoms.stars;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where abyssal stone has crumbled away ({@link AbyssalStoneBlock}): nothing to stand on or see, and anything may be built
 * into it. A minute on it comes back as whole abyssal stone, unless something is in the way (then it waits).
 */
public class CrumbledStoneBlock extends Block {
	/** How long the stone stays gone (ticks), and how long it waits again when something is in the way. */
	public static final int REFORM_TICKS = 1200, BLOCKED_TICKS = 40;

	public CrumbledStoneBlock(Block.Properties properties) {
		super(properties);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!level.getEntitiesOfClass(Entity.class, new AABB(pos), e -> !e.isSpectator()).isEmpty()) {
			level.scheduleTick(pos, this, BLOCKED_TICKS);
			return;
		}
		level.setBlockAndUpdate(pos, Stars.ABYSSAL_STONE.defaultBlockState());
		level.playSound(null, pos, SoundEvents.DEEPSLATE_PLACE, SoundSource.BLOCKS, 0.6F, 0.6F);
	}
}
