package com.jaymoskingdoms.volcanic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A cinderfowl's buried clutch. It hatches on random ticks, a good deal faster where the ground is warm
 * ({@link Volcanic#heat}); cold ground only slows it, never kills it, and nothing tramples it. Broken by hand it gives a warm
 * egg ({@code loot_table/blocks/cinderfowl_egg}).
 */
public class CinderfowlEgg extends Block {
	private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 7.0, 13.0);
	/** Chicks to a clutch. */
	static final int CHICKS_MIN = 1, CHICKS_EXTRA = 2;
	/** A chick's age at hatching (ticks, negative: a baby until it reaches 0). */
	static final int CHICK_AGE = -24000;

	public CinderfowlEgg(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
			level.destroyBlock(pos, true);
			return;
		}
		boolean warm = Volcanic.heat(level, pos.below()) > 0;
		if (random.nextInt(warm ? Volcanic.HATCH_WARM_ONE_IN : Volcanic.HATCH_COLD_ONE_IN) != 0) {
			return;
		}
		level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.7F, 1.3F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 12, 0.2, 0.1, 0.2, 0.05);
		level.removeBlock(pos, false);
		int chicks = CHICKS_MIN + random.nextInt(CHICKS_EXTRA + 1);
		for (int i = 0; i < chicks; i++) {
			Cinderfowl chick = Volcanic.CINDERFOWL.create(level, EntitySpawnReason.BREEDING);
			if (chick != null) {
				chick.setAge(CHICK_AGE);
				chick.snapTo(pos.getX() + 0.5 + (i - 1) * 0.2, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(chick);
			}
		}
	}
}
