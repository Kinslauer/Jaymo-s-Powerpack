package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Crimson obsidian (Soulslike Weaponry), the Decaying King's floor: hard as obsidian, glowing, dripping fire from beneath.
 * It burns whatever walks on it, a little (the dead, the skeletons, it spares).
 */
public class CrimsonObsidianBlock extends Block {
	static final float BURN = 1.0F;

	public CrimsonObsidianBlock(Block.Properties properties) {
		super(properties);
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		if (level instanceof ServerLevel server && !entity.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS)) {
			entity.hurtServer(server, server.damageSources().hotFloor(), BURN);
		}
		super.stepOn(level, pos, state, entity);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(5) != 0) {
			return;
		}
		BlockPos below = pos.below();
		if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
			return;
		}
		level.addParticle(ParticleTypes.FALLING_LAVA, pos.getX() + random.nextDouble(), pos.getY() - 0.05, pos.getZ() + random.nextDouble(), 0.0, 0.0, 0.0);
	}
}
