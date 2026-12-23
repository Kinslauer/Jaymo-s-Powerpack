package com.jaymoskingdoms;

import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * Andy (2026-12-23): "the next time i launch i want to test what the world becomes at max world tier, i want to see
 * everything possible so that should remove every restriction" ({@link MaxWorld}). Turned on, the world's floor is Legend,
 * a player stands in Legend with every rung's deeds and Knowledge 1 to 5, and the world counts as fully aged; turned off,
 * all of it is as it was. (On and off in one tick, so the tests running beside it never see a Legend world.)
 */
public final class MaxWorldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void maxWorldLiftsEverythingAndPutsItBack(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		PlayerSaveData.get(player).setEntityDataSet(true);
		// someone a little way up the ladder: Borderlands, two great foes, their first forged iron and Knowledge 1
		final WorldTiers.Progress start = new WorldTiers.Progress(2, WorldTiers.Progress.FORGED | WorldTiers.Progress.KNOW_1, 1);
		player.setAttached(WorldTiers.PROGRESS, start);
		WorldTiers.set(player, WorldTiers.Tier.BORDERLANDS);
		final int floor = WorldTiers.floor(server);
		check(helper, !MaxWorld.on(server), "max world starts off");
		check(helper, MaxWorld.aged(server, 0L) == 0L, "off, the world's day is its own");

		check(helper, MaxWorld.start(server), "turning it on reports it was off");
		try {
			check(helper, MaxWorld.on(server), "it's on");
			check(helper, WorldTiers.floor(server) == WorldTiers.Tier.LEGEND.ordinal(), "the world's floor is Legend (got %s)", WorldTiers.floor(server));
			check(helper, WorldTiers.of(player) == WorldTiers.Tier.LEGEND, "the player stands in Legend (got %s)", WorldTiers.of(player));
			final WorldTiers.Progress p = WorldTiers.progress(player);
			for (int bit : WorldTiers.Progress.BITS) {
				check(helper, p.has(bit), "every deed is done (missing %s)", WorldTiers.Progress.featKey(bit));
			}
			check(helper, p.foes() >= WorldTiers.foesNeeded(WorldTiers.Tier.LEGEND.ordinal()), "the great foes are counted (got %s)", p.foes());
			check(helper, p.open() == WorldTiers.Tier.LEGEND.ordinal(), "Legend is open (got %s)", p.open());
			check(helper, Knowledge.level(p.feats()) == 5, "Knowledge 5 (got %s)", Knowledge.level(p.feats()));
			check(helper, TierGate.maxGrade(player) >= TierGate.LEGENDARY_GRADE, "Legendary gear is offered (grade %s)", TierGate.maxGrade(player));
			check(helper, ZombieHordes.begun(server), "the hordes have begun");
			check(helper, MaxWorld.aged(server, 0L) >= ZombieHordes.GRACE_DAYS + ZombieHordes.RAMP_DAYS, "the world counts as fully aged");
			check(helper, MaxWorld.aged(server, 0L) >= HordeDays.FIRST_DAY, "horde days can come");
			check(helper, !MaxWorld.start(server), "turning it on again reports it was on");
		} finally {
			MaxWorld.stop(server);
		}

		check(helper, !MaxWorld.on(server), "it's off");
		check(helper, WorldTiers.floor(server) == floor, "the world's floor is back (got %s, was %s)", WorldTiers.floor(server), floor);
		check(helper, WorldTiers.progress(player).equals(start), "the player's deeds are back (got %s)", WorldTiers.progress(player));
		check(helper, WorldTiers.of(player) == WorldTiers.Tier.BORDERLANDS, "the player is back in Borderlands (got %s)", WorldTiers.of(player));
		check(helper, !player.hasAttached(MaxWorld.BEFORE), "nothing is left kept on the player");
		check(helper, !MaxWorld.stop(server), "turning it off again reports it was off");
		helper.succeed();
	}
}
