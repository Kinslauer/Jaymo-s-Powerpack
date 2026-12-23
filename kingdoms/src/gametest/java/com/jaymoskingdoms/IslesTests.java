package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Offshore;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Game tests for what counts as a small island ({@link Isles}), on made-up coasts: which land may hold no kingdom. */
public final class IslesTests {
	private static void check(final GameTestHelper helper, final boolean small, final Offshore.Dry land, final int x, final int z, final String what) {
		if (small != (Offshore.island(land, x, z) && Offshore.narrow(land, x, z, Isles.LEAST))) {
			throw helper.assertionException("%s should%s count as a small island", what, small ? "" : " not");
		}
	}

	private static Offshore.Dry round(final int radius) {
		return (x, z) -> x * x + z * z < radius * radius;
	}

	@GameTest
	public void onlySmallIslandsAreBarred(final GameTestHelper helper) {
		check(helper, true, round(60), 0, 0, "an islet 120 blocks across");
		check(helper, true, round(220), 0, 0, "an island 440 blocks across, from its middle");
		check(helper, true, round(150), 120, 0, "an island 300 blocks across, from its shore");
		check(helper, false, round(300), 0, 0, "an island 600 blocks across");
		check(helper, false, round(3000), 0, 0, "a continent's inland");
		check(helper, false, round(3000), 2950, 0, "a continent's shore");
		check(helper, false, (x, z) -> Math.abs(z) < 100 && x < 100, 0, 0, "a cape");
		check(helper, false, (x, z) -> round(150).at(x, z) || Math.abs(z) < 40 && x > 0, 0, 0, "a headland on a neck of land");
		check(helper, false, (x, z) -> false, 0, 0, "open sea");
		helper.succeed();
	}
}
