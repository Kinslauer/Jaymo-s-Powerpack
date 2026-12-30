package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** How the Spared is laid out: the places are where they should be, clear of each other, and what stands in them is all there to put up. */
public final class SparedPlanTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everyPlaceIsOnItsOwnSide(final GameTestHelper helper) {
		for (final long seed : new long[] {0L, 1L, -77L, 123456789012345L}) {
			final Country land = SparedPlan.country(400, -900, seed);
			for (final Place place : Place.values()) {
				final BlockPos at = land.at(place);
				final double off = at.getX() - land.line(at.getZ());
				check(helper, place.on ? Math.abs(off) <= 16.0 : place.dx > 0 ? off > 60.0 : off < -60.0, "%s is %s off the line", place, off);
				check(helper, land.starting(land.chunk(place).x(), land.chunk(place).z()) == place, "%s should start in its own chunk", place);
				check(helper, land.wild(at.getX(), at.getZ()) == 0.0, "the line should leave %s be", place);
				for (final Place other : Place.values()) {
					if (other != place) {
						check(helper, Math.sqrt(at.distSqr(land.at(other))) > place.clear + other.clear, "%s and %s are too close", place, other);
					}
				}
			}
			final BlockPos cross = land.cross();
			check(helper, land.road(cross.getX(), cross.getZ(), 1.0), "the roads should meet at their crossing");
			check(helper, land.road(land.gate().getX() - 4, land.gate().getZ(), 0.0), "the road should come to the city's gate");
		}
		helper.succeed();
	}

	@GameTest
	public void everythingInThemIsThere(final GameTestHelper helper) {
		for (final Place place : Place.values()) {
			SparedDraw.of(place);
			for (final SparedDraw.Stands one : SparedDraw.buildings(place)) {
				check(helper, helper.getLevel().getServer().getStructureTemplateManager().get(JaymosKingdoms.id(one.template())).isPresent(), "no template %s", one.template());
			}
		}
		check(helper, SparedSketch.unknown().isEmpty(), "there are no such blocks as %s", SparedSketch.unknown());
		helper.succeed();
	}

	@GameTest
	public void theCratersRunAlongTheLine(final GameTestHelper helper) {
		final Country land = SparedPlan.country(0, 0, 5L);
		double deepest = 0.0;
		for (int z = 900; z < 1300; z++) {
			deepest = Math.max(deepest, SparedLine.down(land, 5L, land.line(z), z));
			check(helper, SparedLine.down(land, 5L, land.line(z) + 90.0, z) == 0.0, "nothing should have come down 90 blocks off the line");
		}
		check(helper, deepest > 4.0 && deepest < 12.0, "the deepest crater is %s", deepest);
		helper.succeed();
	}

	/** The smoke's over whichever town is nearer. */
	@GameTest
	public void theSmokeIsOverTheNearerTown(final GameTestHelper helper) {
		final SparedPlan.Country land = SparedPlan.country(0, 0, 7L);
		final net.minecraft.core.BlockPos city = land.at(SparedPlan.Place.CITY), town = land.at(SparedPlan.Place.TOWN);
		if (!SparedWay.nearer(land, city.getX() + 2000.0, city.getZ()).equals(city) || !SparedWay.nearer(land, town.getX() - 2000.0, town.getZ()).equals(town)) {
			throw helper.assertionException("it's over the wrong one");
		}
		helper.succeed();
	}
}
