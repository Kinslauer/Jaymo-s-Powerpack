package com.jaymospowers.power.zfighter.galaxy;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

/** The galaxies and the dark between them: every one can be flown to from every other, and back, with the same sky either side of halfway. */
public final class GalaxyTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everythingIsInsideItsOwn(final GameTestHelper helper) {
		for (final Galaxy one : Galaxy.values()) {
			check(helper, Galaxy.at(one.centre()) == one, "%s should have its own middle", one);
		}
		for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
			for (int step = 0; step < 40; step++) {
				final Vec3 at = SpaceFlight.centre(world, step * 91733L);
				check(helper, at == null || Galaxy.out(at) + SpaceFlight.size(world) < Galaxy.EDGE, "world %s should be inside the edge", world);
			}
		}
		for (final SpacePlaces.Place place : SpacePlaces.ALL) {
			check(helper, Galaxy.out(place.centre()) + place.r() < Galaxy.EDGE, "%s should be inside the edge", place.key());
		}
		helper.succeed();
	}

	@GameTest
	public void eachIsFlownToFromEach(final GameTestHelper helper) {
		for (final Galaxy from : Galaxy.values()) {
			for (final Galaxy to : Galaxy.values()) {
				if (from == to) {
					continue;
				}
				final Vec3 way = from.way(to), going = way.scale(3.0), aside = way.cross(new Vec3(0.3, 1.0, 0.2)).normalize().scale(900.0);
				check(helper, Galaxy.across(from.centre().add(way.scale(Galaxy.HALF - 50.0)), going) == null, "%s: not halfway to %s yet", from, to);
				final Vec3 at = from.centre().add(way.scale(Galaxy.HALF + 5.0)).add(aside), out = Galaxy.across(at, going);
				check(helper, out != null && Galaxy.at(out) == to, "%s should come to %s, not %s", from, to, out);
				check(helper, Galaxy.across(out, going) == null, "and not go straight on from %s", to);
				// the same sky: the one ahead where it was, and the one behind where it was
				check(helper, from.seems(to).subtract(at).distanceTo(to.centre().subtract(out)) < 0.01, "%s should be where it was", to);
				check(helper, from.centre().subtract(at).distanceTo(to.seems(from).subtract(out)) < 0.01, "%s should be behind, where it was", from);
				final Vec3 back = Galaxy.across(out.subtract(way.scale(10.0)), going.scale(-1.0));
				check(helper, back != null && Galaxy.at(back) == from, "and turned round, back to %s, not %s", from, back);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void aShipSteersAcrossWhenItIsMostOfTheWay(final GameTestHelper helper) {
		final Vec3 home = SpaceFlight.homeCentre(), out = Galaxy.OURS.centre().add(Galaxy.OURS.way(Galaxy.SHORE).scale(Galaxy.EDGE + 200.0));
		check(helper, !Galaxy.dark(home, FarShore.SUN), "from home the tear is the way");
		check(helper, Galaxy.dark(out, FarShore.SUN), "out past the edge it's straight on");
		final Vec3 steer = FarShore.toward(out, FarShore.SUN), way = steer.subtract(out).normalize();
		check(helper, way.dot(Galaxy.OURS.way(Galaxy.SHORE)) > 0.999, "and on toward it, not %s", way);
		final double far = FarShore.way(out, FarShore.SUN);
		check(helper, far > Galaxy.HALF && far < Galaxy.HALF * 2.0, "the rest of the way is %s", far);
		helper.succeed();
	}
}
