package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Longbone turning over ({@link LongboneTurn}): that it waits for them to look, goes right over, and has its eye on them after. */
public final class LongboneTurnTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** What's drawn of it: it moves without a jump from start to end, ends just half a turn on, and the eye comes round to face them. */
	@GameTest
	public void itGoesRightOverAndLooksAtThem(final GameTestHelper helper) {
		final Vec3 you = new Vec3(-0.6, 0.3, 0.7).normalize();
		for (int turns = 1; turns <= 3; turns++) {
			final long start = 1234567L * turns;
			final Vec3 eye = LongboneTurn.body(you, start + (LongboneTurn.OPENS + LongboneTurn.SHUTS) / 2.0, Math.PI * turns);
			final LongboneTurn.State state = new LongboneTurn.State(turns, eye, start);
			double was = state.roll(start), most = 0.0;
			check(helper, Math.abs(was - Math.PI * (turns - 1)) < 1.0E-9 && state.ribs(start) == 0.0 && state.open(start) == 0.0, "it should begin as it lay, not at %s", was);
			for (int t = 1; t <= LongboneTurn.OVER + 100; t++) {
				final double now = state.roll(start + t);
				check(helper, now >= was && now - was < 0.03, "it jumps from %s to %s at %s", was, now, t);
				most = Math.max(most, state.open(start + t));
				if (state.open(start + t) > 0.0) {
					final double off = Math.toDegrees(Math.acos(Math.min(1.0, LongboneTurn.space(eye, start + t, now).dot(you))));
					check(helper, off < 3.0, "its eye is %s degrees off them at %s", off, t);
				}
				was = now;
			}
			check(helper, Math.abs(was - Math.PI * turns) < 1.0E-9 && most > 0.99, "it should end just over, its eye having opened: %s, %s", was, most);
			check(helper, state.open(start + LongboneTurn.OVER) == 0.0 && state.ribs(start + LongboneTurn.OVER) == 0.0 && state.breath(start + LongboneTurn.OVER) == 1.0, "and at rest");
			final Vec3 back = LongboneTurn.space(LongboneTurn.body(you, start, was), start, was);
			check(helper, back.distanceTo(you) < 1.0E-9, "there and back should be the same way, not %s", back);
		}
		helper.succeed();
	}

	private static void faces(final ServerPlayer player, final Vec3 way) {
		player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
		player.setXRot((float) -Math.toDegrees(Math.asin(way.y)));
	}

	/** Out in the dark: with their back to it nothing happens; it goes once they look; and it's kept. */
	@GameTest(maxTicks = 1400)
	public void itWaitsToBeLookedAt(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		// (the test server has no deep space: the same place in the test's own level stands for it)
		final ServerLevel space = helper.getLevel();
		LongboneTurn.dark = space;
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.CREATIVE);
		final Vec3 out = new Vec3(-1.0, 0.2, 0.3).normalize(), at = ShoreWorld.LONGBONE.centre().add(out.scale(ShoreWorld.LONGBONE.radius() + 400.0));
		player.teleportTo(space, at.x, at.y, at.z, java.util.Set.of(), 0.0F, 0.0F, true);
		faces(player, out);
		LongboneTurn.forget(server);
		LongboneTurn.again();
		helper.runAfterDelay(80, () -> {
			check(helper, player.level() == space && !LongboneTurn.looks(player), "they should be out there with their back to it");
			check(helper, !LongboneTurn.turned(server) && LongboneTurn.waitsAgain(), "it went with nobody looking");
			faces(player, ShoreWorld.LONGBONE.centre().subtract(player.getEyePosition()).normalize());
			check(helper, LongboneTurn.looks(player), "and now they should be looking at it");
		});
		helper.runAfterDelay(140, () -> check(helper, LongboneTurn.turned(server) && !LongboneTurn.waitsAgain(), "they looked, and it didn't go"));
		helper.runAfterDelay(140 + LongboneTurn.OVER, () -> {
			final LongboneTurn.State state = LongboneTurn.state(server);
			final double now = server.overworld().getGameTime();
			check(helper, state.turns() == 1 && state.age(now) == LongboneTurn.OVER && Math.abs(state.roll(now) - Math.PI) < 1.0E-9, "it should be over, once: %s", state);
			check(helper, LongboneBook.knows(player), "whoever saw it should be in the book");
			LongboneTurn.dark = null;
			LongboneTurn.forget(server);
			check(helper, !LongboneTurn.turned(server), "and forgotten when it's told to be");
			server.getPlayerList().remove(player);
			helper.succeed();
		});
	}
}
