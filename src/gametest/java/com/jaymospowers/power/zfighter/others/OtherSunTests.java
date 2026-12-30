package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

/** The other Overworlds' suns: each in a galaxy of its own, by a tear that takes you there and back, well clear of everything of ours. */
public final class OtherSunTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void eachIsInItsOwnGalaxy(final GameTestHelper helper) {
		for (final OtherSun one : OtherSun.values()) {
			check(helper, OtherSun.of(one.dest()) == one && ZFighterSpace.DESTS[one.dest()].level() == one.level(), "%s should be in its place", one);
			for (final Vec3 at : new Vec3[] {one.sun, one.centre, one.far}) {
				check(helper, OtherSun.at(at) == one && !FarShore.over(at) && !Hollow.over(at), "%s should be its own", at);
				check(helper, FarShore.sun(at) == one.sun, "and lit by its own sun");
			}
			check(helper, OtherSun.at(one.near) == null && !FarShore.over(one.near) && !Hollow.over(one.near), "the way to it should start by ours");
			check(helper, one.centre.distanceTo(one.sun) > one.sunHeat() + OtherSun.RADIUS + 300.0, "%s is too near its sun", one);
			check(helper, SpaceFlight.centre(one.dest()) == one.centre && SpaceFlight.size(one.dest()) == OtherSun.RADIUS, "it should be where it is");
			for (int world = SpaceFlight.HOME; world < ZFighterSpace.HUSH; world++) {
				check(helper, SpaceFlight.centre(world) == null || OtherSun.at(SpaceFlight.centre(world)) == null, "world %s is by the wrong sun", world);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theTearsHangClear(final GameTestHelper helper) {
		for (final OtherSun one : OtherSun.values()) {
			for (int step = 0; step < 4000; step++) {
				for (int world = SpaceFlight.HOME; world < ZFighterSpace.HALFDAY; world++) {
					final Vec3 at = SpaceFlight.centre(world, step * 6173L);
					if (at != null && at.distanceTo(one.near) - SpaceFlight.size(world) < 200.0) {
						throw helper.assertionException("world %s comes too near %s's tear: %s", world, one, at);
					}
				}
			}
			for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
				final SpacePlaces.Place place = SpacePlaces.ALL.get(i);
				check(helper, i == SpacePlaces.tear(one, false) || place.centre().distanceTo(one.near) - place.r() > 260.0, "%s hangs in the way of %s's tear", place.key(), one);
			}
			check(helper, SpacePlaces.ALL.get(SpacePlaces.tear(one, false)).centre().distanceTo(one.near) < 0.01, "our end of %s's is marked wrong", one);
			check(helper, SpacePlaces.ALL.get(SpacePlaces.tear(one, true)).centre().distanceTo(one.far) < 0.01, "its end of %s's is marked wrong", one);
			check(helper, SpacePlaces.gate(one.near) == SpacePlaces.tear(one, false) && SpacePlaces.gate(one.far) == SpacePlaces.tear(one, true), "each should be named for what it is");
		}
		helper.succeed();
	}

	@GameTest
	public void thereAndBack(final GameTestHelper helper) {
		final Vec3 home = SpaceFlight.homeCentre();
		for (final OtherSun one : OtherSun.values()) {
			check(helper, OtherSun.through(one.near.add(0.0, OtherSun.TEAR + 1.0, 0.0), Vec3.ZERO) == null, "beside it isn't in it");
			final Vec3 out = OtherSun.through(one.near.add(2.0, 1.0, 0.0), new Vec3(0.0, 0.0, 1.0));
			check(helper, out != null && OtherSun.at(out) == one && OtherSun.through(out, Vec3.ZERO) == null, "in at ours should be out at %s's, not %s", one, out);
			final Vec3 back = OtherSun.through(one.far, Vec3.ZERO);
			check(helper, back != null && OtherSun.at(back) == null && OtherSun.through(back, Vec3.ZERO) == null, "and back again: %s", back);
			check(helper, FarShore.toward(home, one.centre) == one.near && FarShore.toward(one.centre, home) == one.far, "that's the way to go");
			check(helper, FarShore.way(home, one.centre) < 16000.0, "and it isn't far: %s", FarShore.way(home, one.centre));
			check(helper, FarShore.way(one.centre, Hollow.REEF) < 40000.0, "nor from there to anywhere else");
		}
		check(helper, FarShore.toward(OtherSun.HUSH.centre, OtherSun.SPARED.centre) == OtherSun.HUSH.far, "from one to another it's by our own sun");
		helper.succeed();
	}

	@GameTest
	public void youComeDownWhereYouWentUp(final GameTestHelper helper) {
		for (final OtherSun one : OtherSun.values()) {
			final Vec3 out = one.exit(600.0, -450.0), spot = one.spot(out);
			check(helper, out.distanceTo(one.centre) > OtherSun.RADIUS, "off its face");
			check(helper, Math.abs(spot.x - 600.0) < 1.0 && Math.abs(spot.z + 450.0) < 1.0, "it should be the same place, not %s", spot);
		}
		helper.succeed();
	}
}
