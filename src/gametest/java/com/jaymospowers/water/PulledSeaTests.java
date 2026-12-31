package com.jaymospowers.water;

import com.jaymospowers.core.Solar;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** The sea under a falling world (Andy's Pangaea picks). */
public final class PulledSeaTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Each day's high water is higher than the last's, every one of a day's the same, and when the tide table has it. */
	@GameTest
	public void itClimbsHigherEveryDay(final GameTestHelper helper) {
		int was = SeaTides.MOST;
		for (int day = 0; day < SeaTides.DAYS; day++) {
			final int most = SeaTides.rise((day + 0.5) / SeaTides.DAYS);
			check(helper, most > was, "day %s should come higher than %s eighths, not %s", day, was, most);
			was = most;
		}
		check(helper, was == SeaTides.TALL * SeaTides.MOST && SeaTides.rise(1.0) == was, "the last should be as high as there are cells for, not %s", was);
		for (final long high : Solar.highWaters(0L, Solar.HOME_DAY * 8L)) {
			check(helper, SeaTides.pulled(high, 0.9) >= was - 1, "high water at %s should be all of it, not %s", high, SeaTides.pulled(high, 0.9));
		}
		for (long t = 0L; t < Solar.HOME_DAY * 8L; t += 250L) {
			check(helper, Math.abs(SeaTides.pulled(t, 0.9)) <= was, "it should never pass that, at %s", t);
		}
		helper.succeed();
	}

	/** One height of the sea is so much water in each layer, filled from the bottom up. */
	@GameTest
	public void theLayersFillFromTheBottom(final GameTestHelper helper) {
		for (int sea = SeaTides.DRAWN; sea <= SeaTides.TALL * SeaTides.MOST; sea++) {
			int all = 0, below = SeaTides.MOST;
			for (int layer = -SeaTides.DEEP; layer <= SeaTides.TALL; layer++) {
				final int here = SeaTides.amount(layer, 1.0F, sea);
				check(helper, here == 0 || below == SeaTides.MOST, "layer %s shouldn't hold water over a layer that isn't full, at %s", layer, sea);
				all += here;
				below = here;
			}
			check(helper, all == sea + SeaTides.MOST * (SeaTides.DEEP + 1), "at %s all of it should be there, not %s", sea, all);
		}
		for (int layer = -SeaTides.DEEP; layer <= SeaTides.TALL; layer++) {
			check(helper, SeaTides.amount(layer, 1.0F, 0) == SeaTides.made(layer) && SeaTides.amount(layer, 0.0F, 24) == SeaTides.made(layer), "with the sea at rest layer %s should be as the world made it", layer);
		}
		helper.succeed();
	}
}
