package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.pod.SpaceStops;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The way to the Far Shore: where the tear is, what comes of flying into it, its closing, and the post on the other side. */
public final class FarShoreTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theTearIsWhereTheGlassSays(final GameTestHelper helper) {
		check(helper, SpacePlaces.ALL.get(SpacePlaces.TEAR).centre().distanceTo(FarShore.NEAR) < 0.01, "our end is marked at %s", SpacePlaces.ALL.get(SpacePlaces.TEAR).centre());
		check(helper, SpacePlaces.ALL.get(SpacePlaces.SHORE_TEAR).centre().distanceTo(FarShore.FAR) < 0.01, "their end is marked at %s",
			SpacePlaces.ALL.get(SpacePlaces.SHORE_TEAR).centre());
		final Vec3 post = SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH).centre();
		check(helper, FarShore.over(post) && !FarShore.over(FarShore.NEAR) && FarShore.over(FarShore.FAR), "the post and one end should be over there");
		final double off = post.distanceTo(FarShore.FAR);
		check(helper, off > 200.0 && off < 900.0, "the post should be near the tear, not %s off", off);
		check(helper, post.distanceTo(FarShore.SUN) > FarShore.SUN_HEAT * 1.5, "and well off the sun");
		helper.succeed();
	}

	@GameTest
	public void noWorldRunsIntoIt(final GameTestHelper helper) {
		for (int step = 0; step < 20000; step++) {
			final long time = step * 1733L;
			for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
				final Vec3 at = SpaceFlight.centre(world, time);
				if (at != null && at.distanceTo(FarShore.end(at)) - SpaceFlight.size(world) < FarShore.TEAR + 200.0) {
					throw helper.assertionException("world %s comes too near the tear at %s: %s", world, time, at);
				}
				if (at != null && ShoreWorld.is(world)) {
					final Vec3 post = SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH).centre();
					if (at.distanceTo(post) - SpaceFlight.size(world) < 120.0 || at.distanceTo(FarShore.SUN) - SpaceFlight.size(world) < FarShore.SUN_HEAT) {
						throw helper.assertionException("world %s comes too near the post or its sun at %s: %s", world, time, at);
					}
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void inAtOneEndAndOutOfTheOther(final GameTestHelper helper) {
		final Vec3 going = new Vec3(2.0, 0.0, 1.0);
		check(helper, FarShore.through(FarShore.NEAR.add(0.0, 0.0, FarShore.TEAR + 1.0), going) == null, "beside it isn't in it");
		final Vec3 out = FarShore.through(FarShore.NEAR.add(3.0, 2.0, 0.0), going);
		check(helper, out != null && FarShore.over(out), "in at ours should be out at theirs, not %s", out);
		check(helper, out.subtract(FarShore.FAR).normalize().dot(going.normalize()) > 0.999, "and the same way on");
		check(helper, FarShore.through(out, going) == null, "and clear of it, or they'd go straight back");
		final Vec3 back = FarShore.through(FarShore.FAR, Vec3.ZERO);
		check(helper, back != null && !FarShore.over(back) && FarShore.through(back, Vec3.ZERO) == null, "and back again, even hanging still: %s", back);
		check(helper, FarShore.onward(Vec3.ZERO).length() > 0.5 && FarShore.onward(going).equals(going), "nobody should be left hanging in the way");
		final Vec3 home = SpaceFlight.homeCentre();
		check(helper, FarShore.toward(out, home).equals(FarShore.FAR) && FarShore.toward(FarShore.NEAR, home).equals(home), "home from over there is by the tear");
		check(helper, FarShore.way(out, home) < 20000.0, "and that's how far it is, not %s", FarShore.way(out, home));
		helper.succeed();
	}

	@GameTest
	public void itClosesBehindOskar(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		try {
			FarShore.set(server, true);
			check(helper, FarShore.daysLeft(server) == 0, "it shouldn't be closing by itself");
			FarShore.closes(server);
			check(helper, FarShore.open() && FarShore.daysLeft(server) == FarShore.CLOSES, "it should be open for %s days yet, not %s", FarShore.CLOSES, FarShore.daysLeft(server));
			FarShore.set(server, false);
			check(helper, !FarShore.open() && FarShore.through(FarShore.NEAR, new Vec3(1.0, 0.0, 0.0)) == null, "shut, it should take nobody through");
			FarShore.closes(server);
			check(helper, FarShore.daysLeft(server) == 0, "and what's shut can't begin to close");
		} finally {
			FarShore.set(server, true);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void thePostStands(final GameTestHelper helper) {
		// (far out over the test world: deep space isn't there on this server)
		final ServerLevel level = helper.getLevel();
		final SpacePlaces.Place post = SpacePlaces.ALL.get(SpacePlaces.SHORE_WATCH);
		SpaceStops.ensure(level, post);
		final BlockPos c = BlockPos.containing(post.centre());
		check(helper, level.getBlockState(c.below(4)).is(Blocks.LODESTONE), "its keystone should be laid");
		for (final BlockPos spot : new BlockPos[] {c.offset(0, 1, -2), c.offset(5, 1, 0), c.offset(-4, 1, -4)}) {
			check(helper, level.getBlockState(spot).isAir() && level.getBlockState(spot.above()).isAir() && !level.getBlockState(spot.below()).isAir(), "somebody should be able to stand at %s",
				spot.subtract(c));
		}
		check(helper, level.getBlockState(c.offset(0, 1, 6)).is(Blocks.BLAST_FURNACE) && level.getBlockState(c.offset(5, 1, 4)).is(Blocks.SMITHING_TABLE), "it should have its counters");
		for (int out = 1; out < 17; out++) {
			check(helper, level.getBlockState(c.offset(out, 1, 0)).isAir() && level.getBlockState(c.offset(out, 2, 0)).isAir() && !level.getBlockState(c.offset(out, 0, 0)).isAir(),
				"the way out to the pad should be clear at %s", out);
		}
		// (from the floor up, going out from the middle toward the sun, something should stop you before the dark does)
		for (int up = 4; up <= 5; up++) {
			for (int side = -4; side <= 4; side++) {
				boolean pane = false;
				for (int out = 1; out <= 12 && !pane; out++) {
					pane = !level.getBlockState(c.offset(out, up, side)).isAir();
				}
				check(helper, pane, "the window should be whole, %s up and %s along", up, side);
			}
		}
		check(helper, level.getBlockState(c.offset(10, 5, 0)).is(Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE)), "and of orange glass, not %s", level.getBlockState(c.offset(10, 5, 0)));
		helper.succeed();
	}
}
