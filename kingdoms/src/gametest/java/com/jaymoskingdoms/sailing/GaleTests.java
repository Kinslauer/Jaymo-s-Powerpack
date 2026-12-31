package com.jaymoskingdoms.sailing;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** A falling world's gale: hardest on a crest, next to nothing in the lee. */
public final class GaleTests {
	@GameTest
	public void theCrestTakesTheGaleAndTheValleyDoesnt(final GameTestHelper helper) {
		final double crest = WindPush.shove(1.0F, Winds.CREST), open = WindPush.shove(1.0F, 1.0F), lee = WindPush.shove(1.0F, Winds.ROOF);
		if (!(crest > 1.8 * open && open > 100.0 * lee)) {
			throw helper.assertionException("a crest should take far more than the open, and the lee hardly any: %s, %s, %s", crest, open, lee);
		}
		// (feet on ordinary ground keep a little over half their speed each tick: what they'd be blown along at, against a walk of about 0.216)
		if (crest / (1.0 - 0.546) > 0.15) {
			throw helper.assertionException("somebody should still be able to walk into it on a crest");
		}
		if (WindPush.shove(0.0F, Winds.CREST) != 0.0) {
			throw helper.assertionException("without a falling world there should be no shove at all");
		}
		helper.succeed();
	}
}
