package com.jaymoskingdoms.disasters;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** What the storm compass's needle turns to. The world's cells are set and put back within the one call, so no other test sees them. */
public final class NearestThunderTests {
	@GameTest
	public void theNearestThunderAndNeverPlainRain(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final List<Storm> cells = Storms.cells(level);
		final List<Storm> was = new ArrayList<>(cells);
		final BlockPos none, near;
		try {
			cells.clear();
			cells.add(cell(1, Storm.RAIN, 100.0));
			none = Storms.nearestThunder(level, 0.0, 0.0);
			cells.add(cell(2, Storm.THUNDER, 3000.0));
			cells.add(cell(3, Storm.SUPERCELL, 1000.0));
			near = Storms.nearestThunder(level, 0.0, 0.0);
		} finally {
			cells.clear();
			cells.addAll(was);
		}
		if (none != null) {
			throw helper.assertionException("plain rain is no storm for a compass (got %s)", none);
		}
		if (near == null || near.getX() != 1000) {
			throw helper.assertionException("the nearest thunder is at x 1000, not %s", near);
		}
		helper.succeed();
	}

	private static Storm cell(final int id, final int kind, final double x) {
		return new Storm(id, kind, x, 0.0, 0.0, 0.0, 90.0F, 2400, 100000);
	}
}
