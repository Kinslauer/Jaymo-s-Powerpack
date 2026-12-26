package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/** The world an incursion brings: where its clock puts it, that only one falls at a time, and what beats it. */
public final class IncursionTests {
	private static final int[] WORLDS = {SpaceFlight.HOME, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER,
		ZFighterSpace.VERDANT, ZFighterSpace.SOLMERE};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void hangsItsGapOffTheWorldItFallsOn(final GameTestHelper helper) {
		for (final int world : WORLDS) {
			for (final double gap : new double[] {Incursion.FAR, Incursion.CLOSING, 0.0}) {
				final Incursion.State state = new Incursion.State(world, 0, gap, Incursion.MOST_TURN, 0.0F, 0.0F);
				final Vec3 centre = Incursion.centre(state), target = SpaceFlight.centre(world);
				check(helper, centre != null && target != null, "world %s should have a place in deep space", world);
				final double off = centre.distanceTo(target) - SpaceFlight.size(world) - state.radius();
				check(helper, Math.abs(off - gap) < 0.01, "over world %s it should hang %s off, hangs %s", world, gap, off);
				check(helper, centre.y < 1024.0 && centre.y > -512.0, "over world %s it should stay inside deep space, is at %s", world, centre);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void growsAndClosesIn(final GameTestHelper helper) {
		final Incursion.State far = new Incursion.State(ZFighterSpace.GLACIA, 1, Incursion.FAR, 0.0, 0.0F, 0.0F), near = far.at(20.0);
		check(helper, far.what() == Incursion.Kind.DEAD, "kind 1 should be a dead world");
		check(helper, !far.closing() && near.closing(), "it should close in only on the second half of its way");
		check(helper, Incursion.halfWidth(near) > 10.0 * Incursion.halfWidth(far), "it should fill far more of the sky near than far: %s and %s",
			Incursion.halfWidth(near), Incursion.halfWidth(far));
		check(helper, Math.abs(Incursion.PACE * Incursion.TICKS - Incursion.FAR) < 0.01, "it should come all its way in its time");
		helper.succeed();
	}

	@GameTest
	public void isMetAtItsFace(final GameTestHelper helper) {
		final Vec3 centre = new Vec3(100.0, 0.0, 0.0);
		final Vec3 at = Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(80.0, 0.0, 0.0));
		check(helper, at != null && at.distanceTo(new Vec3(60.0, 0.0, 0.0)) < 1.0E-6, "it should be met at its near face, at 60, was at %s", at);
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(50.0, 0.0, 0.0)) == null, "a way that stops short shouldn't meet it");
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(0.0, 200.0, 0.0)) == null, "a way past it shouldn't meet it");
		check(helper, Blows.meets(centre, 40.0, Vec3.ZERO, new Vec3(-80.0, 0.0, 0.0)) == null, "a way off from it shouldn't meet it");
		helper.succeed();
	}

	@GameTest
	public void onlyOneFalls(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		Incursion.end(server);
		try {
			check(helper, Incursion.centre(Incursion.state(server)) == null, "nothing should be falling to begin with");
			check(helper, Incursion.begin(server, ZFighterSpace.RUSTFALL, Incursion.Kind.LIVING), "one should come over Rustfall");
			check(helper, !Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.LIVING), "a second shouldn't come while the first is on");
			check(helper, Incursion.state(server).target() == ZFighterSpace.RUSTFALL, "the first should still be the one falling");
			// blasts break it and beams push it away, each by its own count
			final float all = Blows.among(server);
			Blows.crack(server, null, Blows.BREAK * all * 0.5F);
			check(helper, Math.abs(Incursion.state(server).cracked() - 0.5F) < 0.01F, "half the blasts should break it half way, not %s", Incursion.state(server).cracked());
			Blows.crack(server, null, Blows.BREAK * all * 0.6F);
			check(helper, !Incursion.state(server).on(), "all the blasts should break it");
			check(helper, Incursion.begin(server, ZFighterSpace.GLACIA, Incursion.Kind.DEAD), "another should come once the first is gone");
			Incursion.set(server, Incursion.state(server).at(500.0));
			Blows.push(server, null, Blows.PUSH * all * 0.5F);
			check(helper, Incursion.state(server).pushed() > 0.49F && Incursion.state(server).gap() > 500.0, "a push should count and throw it back");
			Blows.push(server, null, Blows.PUSH * all * 0.6F);
			check(helper, !Incursion.state(server).on(), "all the pushing should send it away");
			// nobody stops this one
			check(helper, Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING), "another should come");
			Endings.struck(server, Incursion.state(server));
			check(helper, LostWorlds.is(server, ZFighterSpace.CINDER) && LostWorlds.gone(server, "cinder"), "Cinder should be gone");
			check(helper, !LostWorlds.is(server, ZFighterSpace.GLACIA), "Glacia should still be there");
			check(helper, !Incursion.begin(server, ZFighterSpace.CINDER, Incursion.Kind.LIVING), "nothing should fall on a world that's gone");
		} finally {
			LostWorlds.restore(server);
			Incursion.end(server);
		}
		check(helper, !Incursion.state(server).on(), "it should be gone once ended");
		helper.succeed();
	}
}
