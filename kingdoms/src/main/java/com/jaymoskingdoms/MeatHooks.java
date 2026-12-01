package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A meat hook on a post by a fire, to hang a beast on while it's prepared (a camp's cook, {@link Firesides}; a tavern's chef,
 * {@link Taverns}). Andy (2026-12-01), of barbarians: "they should have an animal from earlier in the day every night, a
 * hook to prepare it, and a group to gather". Kitchen's hook; none without Kitchen.
 */
final class MeatHooks {
	/** A hook this near the fire is the one used; a post is put up this far from it at least and at most (blocks). */
	static final int NEAR = 9, OFF = 3, OFF_MOST = 6;

	private MeatHooks() {
	}

	private static @Nullable BlockState hook() {
		return JobHalls.byId("jaymoskitchen:meat_hook");
	}

	/** The hook by {@code fire}, or null. */
	static @Nullable BlockPos near(ServerLevel level, BlockPos fire) {
		BlockState hook = hook();
		if (hook == null) {
			return null;
		}
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(fire.offset(-NEAR, -2, -NEAR), fire.offset(NEAR, 5, NEAR))) {
			if (level.getBlockState(p).is(hook.getBlock()) && (best == null || p.distSqr(fire) < best.distSqr(fire))) {
				best = p.immutable();
			}
		}
		return best;
	}

	/** The hook by {@code fire}, put up on a post of its own if there's none and room for one; null if there isn't. */
	static @Nullable BlockPos ensure(ServerLevel level, BlockPos fire) {
		BlockPos had = near(level, fire);
		BlockState hook = hook();
		if (had != null || hook == null) {
			return had;
		}
		for (int r = OFF; r <= OFF_MOST; r++) {
			for (Direction out : Direction.Plane.HORIZONTAL) {
				for (int along = -r; along <= r; along++) {
					BlockPos at = fire.relative(out, r).relative(out.getClockWise(), along);
					for (int dy = 1; dy >= -1; dy--) {
						BlockPos foot = at.above(dy);
						if (room(level, foot, out) && !Placed.any(level, foot.below())) {
							raise(level, foot, out, hook);
							return foot.above(2).relative(out);
						}
					}
				}
			}
		}
		return null;
	}

	/** Ground to stand the post on, and open air for it, its arm and what hangs from it. */
	private static boolean room(ServerLevel level, BlockPos foot, Direction out) {
		if (!level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) {
			return false;
		}
		for (int y = 0; y <= 3; y++) {
			for (BlockPos p : new BlockPos[] {foot.above(y), foot.above(y).relative(out), foot.above(y).relative(out, 2)}) {
				BlockState s = level.getBlockState(p);
				if (!(s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty())) {
					return false;
				}
			}
		}
		return level.canSeeSky(foot.above(3));
	}

	private static void raise(ServerLevel level, BlockPos foot, Direction out, BlockState hook) {
		BlockState post = Blocks.SPRUCE_FENCE.defaultBlockState();
		for (int y = 0; y < 3; y++) {
			level.setBlock(foot.above(y), post, Block.UPDATE_ALL);
		}
		level.setBlock(foot.above(3), post.setValue(FenceBlock.PROPERTY_BY_DIRECTION.get(out), true), Block.UPDATE_ALL);
		level.setBlock(foot.above(3).relative(out), post.setValue(FenceBlock.PROPERTY_BY_DIRECTION.get(out.getOpposite()), true), Block.UPDATE_ALL);
		level.setBlock(foot.above(2).relative(out), hook, Block.UPDATE_ALL);
		level.playSound(null, foot, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
	}

	/** Where one stands to work at what hangs on {@code hook}. */
	static BlockPos stand(ServerLevel level, BlockPos hook) {
		return Construction.standable(level, hook.below(2), 2);
	}
}
