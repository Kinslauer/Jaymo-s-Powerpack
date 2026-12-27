package com.jaymospowers.core;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Someone moving fast has the land ahead of them asked for first ({@link RoadAhead}). */
public final class RoadAheadTests {
	/** far from every other test, where nothing is made */
	private static final double FAR = 90_000.5;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean there(final ServerLevel level, final double x, final double z) {
		return level.getChunkSource().getChunkNow((int) x >> 4, (int) z >> 4) != null;
	}

	@GameTest
	public void theWayRunsStraightAheadAndNarrows(final GameTestHelper helper) {
		final List<RoadAhead.Stretch> way = RoadAhead.stretches(8.0, 8.0, 0.0, -1.0, 12, 8);
		check(helper, way.size() == RoadAhead.CHUNKS, "%s chunks of it", way.size());
		for (int i = 0; i < way.size(); i++) {
			final RoadAhead.Stretch s = way.get(i);
			check(helper, s.at().x() == 0 && s.at().z() == -(i + 1), "straight ahead: %s", s);
			check(helper, s.radius() + i + 1 <= 14, "no further than a little past the view: %s", s);
			check(helper, i == 0 || s.radius() <= way.get(i - 1).radius(), "nearest first: %s", s);
		}
		check(helper, RoadAhead.stretches(8.0, 8.0, 1.0, 0.0, 3, 5).size() == 3, "a short view asks for no more than it shows");
		helper.succeed();
	}

	@GameTest(maxTicks = 400)
	public void landAheadOfAFastFlightIsMade(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final double x = player.getX(), y = player.getY(), z = player.getZ();
		check(helper, !there(level, FAR, FAR), "nothing is made far away to begin with");
		// (moved and put back within this tick, so the game itself never asks for the land there)
		player.setPos(FAR, y, FAR);
		RoadAhead.look(player, 0);
		player.setPos(FAR + 4.0, y, FAR);
		RoadAhead.look(player, 10);
		player.setPos(FAR + 30.0, y, FAR);
		RoadAhead.look(player, 20);
		player.setPos(x, y, z);
		player.discard();
		helper.succeedWhen(() -> check(helper, there(level, FAR + 30.0 + 16.0 * RoadAhead.CHUNKS, FAR), "the land ahead is being made"));
	}
}
