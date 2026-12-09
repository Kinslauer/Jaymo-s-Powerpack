package com.jaymospowers.power.nanite.gadget;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Nanite foam, set hard: what a thrown can of Nanite Foam swells into. Solid enough to stand on, quick to dig through,
 * gives nothing back, and crumbles away on its own after about a minute.
 */
public class NaniteFoamBlock extends Block {
	/** How long it lasts (ticks), give or take a few seconds. */
	public static final int LASTS = 1200;

	public NaniteFoamBlock(final Properties properties) {
		super(properties);
	}

	@Override
	protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState oldState, final boolean movedByPiston) {
		if (!oldState.is(this)) {
			level.scheduleTick(pos, this, LASTS - 200 + level.getRandom().nextInt(400));
		}
	}

	/** Time's up: it crumbles. */
	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		level.destroyBlock(pos, false);
	}
}
