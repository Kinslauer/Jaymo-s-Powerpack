package com.jaymospowers.power.zfighter.parthenon;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** The Parthenon's own world, which only a world with every dimension of ours has. */
public final class InsideWorldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itsWorldIsLaidAndEachHoldHasItsOwn(final GameTestHelper helper) {
		final ServerLevel inside = helper.getLevel().getServer().getLevel(Inside.LEVEL);
		check(helper, inside != null, "its world should be there");
		for (final int hold : new int[] {1, 2}) {
			final BlockPos clamp = HullLand.clamp(4).offset(Inside.middle(hold), 0, 0), start = new BlockPos(Inside.middle(hold), HullLand.FLOOR, 3);
			inside.getChunkAt(clamp);
			inside.getChunkAt(start);
			check(helper, inside.getBlockState(clamp).is(Hull.CLAMP), "hold %s should have its clamp at %s, there's %s", hold, clamp, inside.getBlockState(clamp));
			check(helper, Hull.of(inside.getBlockState(start)) && inside.getBlockState(start.above()).isAir(), "hold %s should have a floor to come in on", hold);
		}
		check(helper, HullLand.middle(Inside.middle(3) + 39) == Inside.middle(3) && HullLand.middle(Inside.middle(3) - 39) == Inside.middle(3), "each should be its own");
		helper.succeed();
	}
}
