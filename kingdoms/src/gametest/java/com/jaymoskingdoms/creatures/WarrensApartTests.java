package com.jaymoskingdoms.creatures;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;

/** The land round someone who stays in the hills doesn't fill up with diggers' warrens ({@link Haunts}). */
public final class WarrensApartTests {
	/** Ten hours in one place: a chunk looked at every five seconds, one look in four coming up. */
	private static final int LOOKS = 10 * 3600 / 5;

	@GameTest
	public void aHomeInTheHillsKeepsAFewWarrensRoundIt(final GameTestHelper helper) {
		// (either side of chunk 0, where a key could lose a sign)
		for (final int home : new int[] {0, -2000, 3000}) {
			final RandomSource random = RandomSource.create(home + 7L);
			final Set<Long> rolled = new HashSet<>();
			final List<int[]> warrens = new ArrayList<>();
			for (int i = 0; i < LOOKS; i++) {
				final int cx = home + random.nextInt(13) - 6, cz = -home + random.nextInt(13) - 6;
				if (random.nextFloat() < Haunts.WARREN * 4 && !Haunts.warrenNear(rolled, cx, cz) && rolled.add(Haunts.key(cx, cz, Haunts.WARREN_KEY))) {
					warrens.add(new int[] {cx, cz});
				}
			}
			if (warrens.size() < 2 || warrens.size() > 9) {
				throw helper.assertionException("round chunk %s there are %s warrens after ten hours, not a few", home, warrens.size());
			}
			for (final int[] a : warrens) {
				for (final int[] b : warrens) {
					final double apart = Math.hypot(a[0] - b[0], a[1] - b[1]) * 16.0;
					if (a != b && apart < Haunts.WARREN_APART) {
						throw helper.assertionException("two warrens %s blocks apart", apart);
					}
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void onlyAWarrensMarkKeepsAWarrenOff(final GameTestHelper helper) {
		final Set<Long> rolled = new HashSet<>();
		rolled.add(Haunts.key(-5, 9, Haunts.WARREN_KEY + 1));
		helper.assertFalse(Haunts.warrenNear(rolled, -5, 9), "a grave's chunk was taken for a warren's");
		rolled.add(Haunts.key(-5, 9, Haunts.WARREN_KEY));
		helper.assertTrue(Haunts.warrenNear(rolled, -4, 8), "a warren beside another was let by");
		helper.assertFalse(Haunts.warrenNear(rolled, -5 + 7, 9), "a warren seven chunks off was kept away");
		helper.succeed();
	}
}
