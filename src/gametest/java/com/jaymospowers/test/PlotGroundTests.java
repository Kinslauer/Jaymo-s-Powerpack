package com.jaymospowers.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** What every other test stands on: the ground a chunk out from a plot is awake before its test begins, wherever the plot was put. */
public final class PlotGroundTests {
	@GameTest
	public void theGroundRoundAPlotIsAwake(final GameTestHelper helper) {
		for (final int x : new int[] {-16, 4, 23}) {
			for (final int z : new int[] {-16, 4, 23}) {
				final BlockPos at = helper.absolutePos(new BlockPos(x, 1, z));
				if (!helper.getLevel().isPositionEntityTicking(at)) {
					throw helper.assertionException("the ground at %s %s from the plot's corner is asleep", x, z);
				}
			}
		}
		helper.succeed();
	}
}
