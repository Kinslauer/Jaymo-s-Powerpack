package com.jaymoskingdoms;

import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Clears what earlier tests left high over a test's plot. A plot is used again by the next batch, and only its own small box is
 * emptied for it: anything above that stays, and spoils a test that flies up from it or asks how high the ground is there.
 */
public final class OpenSky {
	/** How far (blocks) round the plot's corner it clears: a plot and as much again on every side. */
	private static final int LOW = -8, HIGH = 16;

	private OpenSky() {
	}

	/** Air over the plot from {@code up} blocks above its floor. What was there is logged, by height, to find the test it is from. */
	public static void over(final GameTestHelper helper, final int up) {
		final ServerLevel level = helper.getLevel();
		final TreeMap<Integer, String> found = new TreeMap<>();
		final BlockPos corner = helper.absolutePos(BlockPos.ZERO);
		for (final BlockPos column : BlockPos.betweenClosed(corner.offset(LOW, up, LOW), corner.offset(HIGH, up, HIGH))) {
			final BlockPos.MutableBlockPos at = column.mutable();
			for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()) - 1; y >= corner.getY() + up; y--) {
				at.setY(y);
				if (!level.getBlockState(at).isAir()) {
					found.putIfAbsent(y - corner.getY(), level.getBlockState(at) + " at " + at.subtract(corner).toShortString());
					level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				}
			}
		}
		if (!found.isEmpty()) {
			JaymosKingdoms.LOGGER.info("Over this test's plot, left by another: {}", found);
		}
	}
}
