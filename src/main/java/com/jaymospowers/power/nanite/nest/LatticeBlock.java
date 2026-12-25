package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lattice: a frame of cubes round a pane of glass, glowing softly. A scout swarm riding it goes through it (see
 * LatticeRideRules); anything else bumps into it. Lightning charges it ({@link LatticeStorms}): struck lattice, and the
 * lattice joined to it, blazes for a minute (light 12, sparks crackling over it), gives a full redstone signal all round, and
 * feeds a little energy to anyone with nanites in them beside it.
 */
public final class LatticeBlock extends TransparentBlock {
	public static final BooleanProperty CHARGED = BooleanProperty.create("charged");
	/** How long a charge lasts (ticks). */
	public static final int CHARGE = 1200;

	public LatticeBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(CHARGED, false));
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(CHARGED);
	}

	/** Charged: on, and off again in a minute (or a little more: they don't all go out at once). */
	public static void charge(final ServerLevel level, final BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof LatticeBlock lattice) {
			if (!state.getValue(CHARGED)) {
				level.setBlock(pos, state.setValue(CHARGED, true), Block.UPDATE_ALL);
			}
			level.scheduleTick(pos, lattice, CHARGE + level.getRandom().nextInt(40));
		}
	}

	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (state.getValue(CHARGED)) {
			level.setBlock(pos, state.setValue(CHARGED, false), Block.UPDATE_ALL);
			if (random.nextInt(6) == 0) {
				level.playSound(null, pos, NanoSounds.LATTICE_FADE, SoundSource.BLOCKS, 0.5F, 0.9F + random.nextFloat() * 0.2F);
			}
		}
	}

	@Override
	public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
		if (!state.getValue(CHARGED)) {
			return;
		}
		if (random.nextInt(3) == 0) {
			final Direction face = Direction.getRandom(random);
			final double x = pos.getX() + 0.5 + face.getStepX() * 0.52 + (face.getStepX() == 0 ? random.nextDouble() - 0.5 : 0.0);
			final double y = pos.getY() + 0.5 + face.getStepY() * 0.52 + (face.getStepY() == 0 ? random.nextDouble() - 0.5 : 0.0);
			final double z = pos.getZ() + 0.5 + face.getStepZ() * 0.52 + (face.getStepZ() == 0 ? random.nextDouble() - 0.5 : 0.0);
			level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, face.getStepX() * 0.05, face.getStepY() * 0.05, face.getStepZ() * 0.05);
		}
		if (random.nextInt(60) == 0) {
			level.playLocalSound(pos, NanoSounds.LATTICE_CRACKLE, SoundSource.BLOCKS, 0.3F, 0.8F + random.nextFloat() * 0.4F, false);
		}
	}

	@Override
	protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Player player && NanoAttachments.latticeRiding(player)) {
			return Shapes.empty();
		}
		return super.getCollisionShape(state, level, pos, context);
	}

	@Override
	protected boolean isSignalSource(final BlockState state) {
		return state.getValue(CHARGED);
	}

	@Override
	protected int getSignal(final BlockState state, final BlockGetter level, final BlockPos pos, final Direction direction) {
		return state.getValue(CHARGED) ? 15 : 0;
	}
}
