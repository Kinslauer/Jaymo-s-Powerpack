package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A nanite nest's heart, in the foot of its spire: a bright core in a cage, open on its four sides. Nothing mines it; cold
 * packed against those sides freezes it (see NaniteNest), and {@link #FROST} shows how far that has got: rime creeping over
 * the cage and the core going dull.
 */
public final class NestHeartBlock extends Block {
	/** How far it's frozen, as it looks: 0 warm, 3 nearly gone. */
	public static final IntegerProperty FROST = IntegerProperty.create("frost", 0, 3);

	public NestHeartBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FROST, 0));
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FROST);
	}

	@Override
	public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
		final double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 1.4;
		final double y = pos.getY() + 0.5 + (random.nextDouble() - 0.5) * 1.4;
		final double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 1.4;
		if (random.nextInt(3) < state.getValue(FROST)) {
			level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, 0.0, -0.01, 0.0);
		} else {
			level.addParticle(new DustParticleOptions(random.nextInt(4) == 0 ? NaniteMobs.BLACK : NaniteMobs.AMETHYST, 0.6F + random.nextFloat() * 0.4F),
				x, y, z, 0.0, 0.03, 0.0);
		}
	}
}
