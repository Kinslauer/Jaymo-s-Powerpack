package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farworld.FarWorld;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

/** The Far Shore's six worlds, as far as they can be asked without making one: the test server has only the Overworld. */
public final class ShoreWorldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void eachHasItsPlaceOnTheMap(final GameTestHelper helper) {
		for (final ShoreWorld world : ShoreWorld.values()) {
			check(helper, ZFighterSpace.DESTS[world.dest()].key().equals(world.key), "%s is at %s's place on the map", world, ZFighterSpace.DESTS[world.dest()].key());
			check(helper, ZFighterSpace.DESTS[world.dest()].level() == world.level(), "and goes to %s", ZFighterSpace.DESTS[world.dest()].level());
			check(helper, FarShore.over(world.centre(0L)) && SpaceFlight.size(world.dest()) == world.radius(), "%s should hang by the red sun", world);
			check(helper, FarWorld.byKey(world.key) != null && FarWorld.byKey(world.key).dest == world.dest() && FarWorld.byKey(world.key).shore(), "%s should have a metal of its own", world);
			check(helper, ZFighterSpace.cost(world.dest(), ShoreWorld.FATHOM.level()) <= ZFighterSpace.MAX_FUEL, "%s should be in a full tank's reach", world);
		}
		helper.succeed();
	}

	@GameTest
	public void somewhereToStandOnEach(final GameTestHelper helper) {
		for (long seed = 1L; seed <= 12L; seed++) {
			for (final ShoreWorld world : ShoreWorld.values()) {
				final ShoreLand land = ShoreLand.of(world, seed * 7919L);
				final int x = world == ShoreWorld.TWAIN ? 60 : world == ShoreWorld.WORKS ? 40 : 0;
				final BlockPos at = land.landing(x, world == ShoreWorld.WORKS ? 40 : 0);
				final int under = land.ground(at.getX(), at.getZ());
				check(helper, world == ShoreWorld.FATHOM ? at.getY() > ShoreLand.SEA : at.getY() == under + 1, "%s (seed %s): landing at %s over ground at %s", world, seed, at, under);
				check(helper, Math.hypot(at.getX(), at.getZ()) < 700.0, "%s (seed %s): the landing is far off, at %s", world, seed, at);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void twainTurnsOver(final GameTestHelper helper) {
		final Vec3 at = new Vec3(300.5, 130.0, -200.5), other = TwainWeight.mirrored(at);
		check(helper, other.y < ShoreWorld.MIDDLE && other.z > ShoreWorld.OTHER / 2.0, "over the middle should be under it on the other land, not %s", other);
		check(helper, TwainWeight.mirrored(other).distanceTo(at) < 1.0E-6, "and there and back is where you were");
		check(helper, TwainWeight.pull(60.0) == 1.0 && TwainWeight.pull(ShoreWorld.MIDDLE) < 0.3, "you should weigh least in the middle");
		check(helper, TwainWeight.open(0.0, 0.0) && TwainWeight.open(4.0, ShoreWorld.OTHER) && !TwainWeight.open(200.0, 0.0), "the Eye should be open on both sides, and nowhere else");
		final int[] seen = {0};
		final ShoreLand land = ShoreLand.of(ShoreWorld.TWAIN, 5L);
		for (int x = -1200; x < 1200; x += 60) {
			for (int z = -1200; z < 1200; z += 60) {
				if (land.well(0, x, z) != null) {
					seen[0]++;
				}
			}
		}
		check(helper, seen[0] > 100, "there should be wells all over it");
		helper.succeed();
	}

	@GameTest
	public void halfdayGoesFromNightToNoon(final GameTestHelper helper) {
		int last = 0;
		for (int x = -1400; x <= 1400; x += 200) {
			final int band = ShoreLand.band(x, 0);
			check(helper, band >= last, "it should only get later going east (%s at %s)", band, x);
			last = band;
		}
		check(helper, ShoreLand.band(-1400, 0) == 0 && ShoreLand.band(0, 0) == 2 && ShoreLand.band(1400, 0) == 4, "night, evening, noon");
		check(helper, ShoreLand.band(-230, 0) == 0 && ShoreLand.band(230, 0) == 4 && ShoreWorld.day(-300.0) == 0.0 && ShoreWorld.day(300.0) == 1.0, "and all of it in 600 blocks");
		check(helper, ShoreWorld.HALFDAY.sunHeight(-1400.0) < 0.0 && ShoreWorld.HALFDAY.sunHeight(1400.0) > 0.6, "and the sun with it");
		helper.succeed();
	}
}
