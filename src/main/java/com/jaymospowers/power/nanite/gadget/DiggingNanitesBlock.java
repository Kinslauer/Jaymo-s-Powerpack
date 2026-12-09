package com.jaymospowers.power.nanite.gadget;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A block a Nanite Digger's wave has reached, turned into nanites: churning silver cubes in the block's place. A moment
 * later it dissolves into the air and drops what the block was made of (see DiggingNanitesBlockEntity).
 */
public class DiggingNanitesBlock extends BaseEntityBlock {
	/** How long a block stays as nanites before it dissolves (ticks). */
	public static final int HOLD = 14;

	public DiggingNanitesBlock(final Properties properties) {
		super(properties);
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
		return new DiggingNanitesBlockEntity(pos, state);
	}

	@Override
	protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState oldState, final boolean movedByPiston) {
		if (!oldState.is(this)) {
			level.scheduleTick(pos, this, HOLD);
		}
	}

	/** Time's up: it dissolves. */
	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (level.getBlockEntity(pos) instanceof DiggingNanitesBlockEntity nanites) {
			nanites.dissolve(level);
		} else {
			level.removeBlock(pos, false);
		}
	}
}
