package com.jaymoskingdoms.disasters;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** What a world falling on ours does to the land under it (Andy's Pangaea picks). */
public final class FallingWorldLandTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Broken later, more of it comes down and bigger; and it stops. */
	@GameTest
	public void theLaterItsBrokenTheWorseItComesDown(final GameTestHelper helper) {
		check(helper, Wreckage.every(1.0F) < Wreckage.every(0.0F), "the pieces should come faster the later it was broken");
		int early = 0, last = 0;
		for (int i = 0; i < 100; i++) {
			early += Wreckage.magnitude(0.0F, i / 100.0F);
			last += Wreckage.magnitude(1.0F, i / 100.0F);
			check(helper, Wreckage.magnitude(1.0F, i / 100.0F) <= Magnitude.CATASTROPHIC && Wreckage.magnitude(0.0F, i / 100.0F) >= Magnitude.SEVERE, "each should be big enough to crater a town, and no worse than there is");
		}
		check(helper, last > early, "and be bigger: %s against %s", last, early);
		check(helper, !Wreckage.falling(), "nothing should be coming down yet");
		helper.succeed();
	}
}
