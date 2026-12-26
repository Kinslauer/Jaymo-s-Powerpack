package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.core.gifted.Gifted;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;

/** The Farwatch: who's left, who comes after, and what those at a falling world do to it. */
public final class FarwatchTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theDeadAreFollowed(final GameTestHelper helper) {
		final Farwatch.Roll fallen = Farwatch.Roll.FULL.fell(Farwatch.Who.SERRAT, 100L);
		check(helper, fallen.gone(Farwatch.Who.SERRAT) && !fallen.gone(Farwatch.Who.ONDRIC), "only Serrat should be gone");
		final Farwatch.Roll after = fallen.spend(Farwatch.Who.SERRAT).heir(Farwatch.Who.SERRAT);
		check(helper, !after.gone(Farwatch.Who.SERRAT) && after.holder(Farwatch.Who.SERRAT) == 1, "somebody new should have the place");
		check(helper, after.spent().isEmpty(), "whoever comes after has spent nothing");
		helper.succeed();
	}

	@GameTest
	public void theirGiftsAreReal(final GameTestHelper helper) {
		for (final Farwatch.Who who : Farwatch.Who.values()) {
			check(helper, who.gift == null || Gifted.giftable().contains(who.gift), "%s should have a gift anyone can be given, not %s", who, who.gift);
			check(helper, Farwatch.Who.byKey(who.key()) == who, "%s should be found by name", who);
		}
		helper.succeed();
	}

	@GameTest
	public void slowHoldAndWindItBack(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Farwatch.Roll was = Farwatch.roll(server);
		try {
			Farwatch.set(server, Farwatch.Roll.FULL);
			FarwatchMeetings.come(server, java.util.List.of("dunna", "ondric", "oskar"));
			final double slowed = FarwatchMeetings.pace(server, 0.6F, 20);
			check(helper, slowed > 0.8 && slowed < 0.9, "Dunna should slow it, to %s", slowed);
			check(helper, FarwatchMeetings.woundBack(server, 0.8F) > 0.0, "Oskar should wind it back when it's near");
			check(helper, FarwatchMeetings.woundBack(server, 0.8F) == 0.0, "but only once");
			check(helper, FarwatchMeetings.pace(server, 0.95F, 20) == 0.0 && FarwatchMeetings.pace(server, 0.95F, 20) == 0.0, "Ondric should hold it");
			check(helper, !Farwatch.roll(server).gone(Farwatch.Who.ONDRIC), "the first time shouldn't kill him");
		} finally {
			server.overworld().removeAttached(FarwatchMeetings.FALL);
			Farwatch.set(server, was);
		}
		helper.succeed();
	}
}
