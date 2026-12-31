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

	/** On the last day the ground shakes more often and harder as it goes, from one rumble to hardly a gap. */
	@GameTest
	public void theLastDayBuildsFromARumble(final GameTestHelper helper) {
		check(helper, LastDay.into(-1) < 0.0F && LastDay.into(LastDay.DAY + 1) < 0.0F, "nothing should come before the last day, or with nothing falling");
		check(helper, LastDay.into(LastDay.DAY) == 0.0F && LastDay.into(0) == 1.0F, "the last day should run from 0 to 1");
		int was = Integer.MAX_VALUE, strongest = 0;
		for (int i = 0; i <= 20; i++) {
			final float day = i / 20.0F;
			final int every = LastDay.every(day, LastDay.QUAKE_FIRST, LastDay.QUAKE_LAST);
			check(helper, every < was, "the shocks should come closer together all day: %s after %s", every, was);
			was = every;
			strongest = Math.max(strongest, LastDay.magnitude(day, 0.99F));
		}
		check(helper, was == LastDay.QUAKE_LAST && strongest == Magnitude.GREAT, "ending with great ones close together");
		check(helper, LastDay.magnitude(0.0F, 0.99F) == Magnitude.MINOR, "and beginning with one low rumble");
		helper.succeed();
	}

	/** Shocks asked for by a falling world bring none of their own after it, and the next waits its turn. */
	@GameTest
	public void aShockWaitsForTheLast(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final net.minecraft.world.phys.Vec3 far = new net.minecraft.world.phys.Vec3(400000.0, 80.0, 400000.0);
		final java.util.List<Calamity> was = new java.util.ArrayList<>(Calamities.SERVER);
		try {
			check(helper, !Earthquakes.shaking(far.x, far.z), "it should be still to begin with");
			Earthquakes.sky(level, far, Magnitude.SEVERE, level.getRandom());
			check(helper, Earthquakes.shaking(far.x, far.z), "it should shake now");
			check(helper, Calamities.SERVER.stream().filter(c -> !was.contains(c) && c.kind == Calamity.QUAKE).allMatch(c -> c.aftershock), "with nothing to follow it");
		} finally {
			Calamities.SERVER.removeIf(c -> !was.contains(c));
		}
		helper.succeed();
	}

	/** The waves come closer together too, and there's always time to see the sea go out and get off the shore. */
	@GameTest
	public void theSeaDrawsBackBeforeEachWave(final GameTestHelper helper) {
		check(helper, LastDay.every(1.0F, LastDay.WAVE_FIRST, LastDay.WAVE_LAST) * 0.8F > LastDay.DRAWS + 400, "one wave should be done before the sea draws back for the next");
		check(helper, LastDay.DRAWS >= 300, "it should be back at least a quarter of a minute first, not %s ticks", LastDay.DRAWS);
		check(helper, LastDay.WAVE_MOST < Magnitude.GREAT, "the last day's waves should be ones you can outrun");
		helper.succeed();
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
