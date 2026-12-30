package com.jaymospowers.power.zfighter.hollow;

import com.jaymospowers.power.web.ReefHeart;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** The way through the Hollow to the Black Reef's galaxy: where its ends are, who it takes, and that nothing runs into it. */
public final class HollowTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theReefIsAloneInTheDark(final GameTestHelper helper) {
		final Vec3 reef = SpaceFlight.centre(ZFighterSpace.REEF);
		check(helper, reef != null && Hollow.over(reef) && SpaceFlight.size(ZFighterSpace.REEF) > SpaceFlight.HOME_RADIUS * 3.0, "the Reef should be past the Hollow, and huge: %s", reef);
		for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
			final Vec3 at = SpaceFlight.centre(world);
			check(helper, at == null || Hollow.over(at) == (world == ZFighterSpace.REEF || world == ZFighterSpace.DIMMET), "world %s should be %s", world, world == ZFighterSpace.REEF || world == ZFighterSpace.DIMMET ? "there" : "somewhere else");
		}
		check(helper, FarShore.sun(reef).distanceTo(reef) - FarShore.sunHeat(reef) > 1.0E6, "no sun should be near it");
		check(helper, SpacePlaces.ALL.get(SpacePlaces.HOLLOW).centre().distanceTo(Hollow.NEAR) < 0.01, "our end is marked at %s", SpacePlaces.ALL.get(SpacePlaces.HOLLOW).centre());
		check(helper, SpacePlaces.ALL.get(SpacePlaces.HOLLOW_HOME).centre().distanceTo(Hollow.FAR) < 0.01, "its end is marked at %s", SpacePlaces.ALL.get(SpacePlaces.HOLLOW_HOME).centre());
		check(helper, Hollow.FAR.distanceTo(Hollow.REEF) - Hollow.REEF_RADIUS > Hollow.PULL + 200.0, "the way home should stand clear of it");
		helper.succeed();
	}

	@GameTest
	public void nothingIsDrawnIn(final GameTestHelper helper) {
		for (int step = 0; step < 20000; step++) {
			final long time = step * 1733L;
			for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
				final Vec3 at = SpaceFlight.centre(world, time);
				if (at != null && at.distanceTo(Hollow.end(at)) - SpaceFlight.size(world) < Hollow.PULL) {
					throw helper.assertionException("world %s comes too near the Hollow at %s: %s", world, time, at);
				}
			}
		}
		for (final SpacePlaces.Place place : SpacePlaces.ALL) {
			final double off = place.centre().distanceTo(Hollow.end(place.centre()));
			check(helper, place.kind() == SpacePlaces.Kind.HOLLOW || off - place.r() > Hollow.PULL + 100.0, "%s hangs too near the Hollow: %s", place.key(), off);
		}
		helper.succeed();
	}

	@GameTest
	public void inAtOneEndAndOutOfTheOther(final GameTestHelper helper) {
		check(helper, Hollow.through(Hollow.NEAR.add(0.0, Hollow.MOUTH + 1.0, 0.0), Vec3.ZERO) == null, "beside it isn't in it");
		final Vec3 out = Hollow.through(Hollow.NEAR.add(3.0, 2.0, 0.0), new Vec3(0.0, 0.0, 1.0));
		check(helper, out != null && Hollow.over(out) && !Hollow.in(out), "in at ours should be out at theirs, not %s", out);
		check(helper, Hollow.pull(out) == Vec3.ZERO, "and clear of its pull");
		check(helper, Hollow.onward(Hollow.NEAR, Vec3.ZERO).normalize().dot(Hollow.REEF.subtract(out).normalize()) > 0.99, "with the Reef ahead");
		final Vec3 back = Hollow.through(Hollow.FAR, Vec3.ZERO);
		check(helper, back != null && !Hollow.over(back) && !FarShore.over(back) && Hollow.pull(back) == Vec3.ZERO, "and back again: %s", back);
		check(helper, Hollow.pull(Hollow.NEAR.add(200.0, 0.0, 0.0)).x < 0.0, "near it, it should draw you in");
		helper.succeed();
	}

	@GameTest
	public void theWayGoesByWhatLeadsThere(final GameTestHelper helper) {
		final Vec3 home = SpaceFlight.homeCentre(), reef = Hollow.REEF, shore = ShoreWorld.HALFDAY.centre();
		check(helper, FarShore.toward(home, reef) == Hollow.NEAR && FarShore.toward(reef, home) == Hollow.FAR, "between home and the Reef it's the Hollow");
		check(helper, FarShore.toward(home, shore) == FarShore.NEAR && FarShore.toward(shore, home) == FarShore.FAR, "between home and the Far Shore it's the tear still");
		check(helper, FarShore.toward(shore, reef) == FarShore.FAR && FarShore.toward(reef, shore) == Hollow.FAR, "between those two it's by our own sun");
		check(helper, FarShore.way(home, reef) < 10000.0 && FarShore.way(shore, reef) < 30000.0, "and none of it is far: %s and %s", FarShore.way(home, reef), FarShore.way(shore, reef));
		check(helper, SpacePlaces.gate(Hollow.NEAR) == SpacePlaces.HOLLOW && SpacePlaces.gate(FarShore.FAR) == SpacePlaces.SHORE_TEAR, "each should be named for what it is");
		helper.succeed();
	}

	@GameTest
	public void itKnowsWhoBeatARedOne(final GameTestHelper helper) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "stranger"));
		check(helper, !Hollow.lets(player, Hollow.NEAR), "a stranger should be thrown back");
		check(helper, Hollow.lets(player, Hollow.FAR), "but nobody is kept from coming home");
		ReefWorld.chart(player);
		check(helper, Hollow.lets(player, Hollow.NEAR), "whoever has its chart should go through");
		helper.succeed();
	}

	@GameTest
	public void itsHeartBeatsTwiceAMinute(final GameTestHelper helper) {
		check(helper, ReefHeart.beats(0L) && ReefHeart.beats(ReefHeart.EVERY) && !ReefHeart.beats(1L), "it should beat every %s ticks", ReefHeart.EVERY);
		float most = 0.0F;
		int lit = 0;
		for (int t = 0; t < ReefHeart.EVERY; t++) {
			final float glow = ReefHeart.glow(t, 0.0);
			check(helper, glow >= 0.0F && glow <= 1.0F, "its light should stay in bounds: %s at %s", glow, t);
			most = Math.max(most, glow);
			lit += glow > 0.1F ? 1 : 0;
		}
		check(helper, most > 0.6F && lit > 60 && lit < 160, "it should light the land for a few seconds: %s ticks, %s at the most", lit, most);
		check(helper, ReefHeart.glow(10.0, 0.0) > ReefHeart.glow(10.0, 1.0), "and climb from the bottom");
		helper.succeed();
	}
}
