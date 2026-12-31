package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.night.undead.HordeDays;
import com.jaymoskingdoms.night.undead.ZombieHordes;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * Andy (2026-12-23): "the next time i launch i want to test what the world becomes at max world tier, i want to see
 * everything possible so that should remove every restriction" ({@link MaxWorld}). Turned on, the world's floor is Legend,
 * a player stands in Legend with their deeds as they were, and the world counts as fully aged; turned off, the tiers are as
 * they were and what was gained meanwhile stays. Knowledge is its own command ({@link Knowledge#set}). It runs in a batch
 * of its own ({@link #ALONE}): turning it on lifts every player on the server, the other tests' mock players too (a tier
 * up puts the Rung Journal in their inventory, and the log carrying tests beside it failed).
 */
public final class MaxWorldTests {
	private static final String ALONE = "jaymoskingdoms-test:max_world";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(environment = ALONE)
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
			check(helper, p.open() == WorldTiers.Tier.LEGEND.ordinal(), "Legend is open (got %s)", p.open());
			check(helper, p.feats() == start.feats() && p.foes() == start.foes(), "the deeds and great foes are left as they were (got %s)", p);
			check(helper, TierGate.maxGrade(player) >= TierGate.LEGENDARY_GRADE, "Legendary gear is offered (grade %s)", TierGate.maxGrade(player));
			check(helper, ZombieHordes.begun(server), "the hordes have begun");
			check(helper, MaxWorld.aged(server, 0L) >= ZombieHordes.GRACE_DAYS + ZombieHordes.RAMP_DAYS, "the world counts as fully aged");
			check(helper, MaxWorld.aged(server, 0L) >= HordeDays.FIRST_DAY, "horde days can come");
			check(helper, !MaxWorld.start(server), "turning it on again reports it was on");
			// Knowledge on its own: up to 5, then down to 2 (the other deeds untouched), then 5 again, gained while it's on
			Knowledge.set(player, 5);
			check(helper, Knowledge.level(player) == 5, "Knowledge set to 5 (got %s)", Knowledge.level(player));
			Knowledge.set(player, 2);
			check(helper, Knowledge.level(player) == 2, "Knowledge set down to 2 (got %s)", Knowledge.level(player));
			check(helper, WorldTiers.progress(player).has(WorldTiers.Progress.FORGED), "the forged deed stays");
			check(helper, !WorldTiers.progress(player).has(WorldTiers.Progress.KNOW_3), "nothing above level 2 is left");
			Knowledge.set(player, 5);
		} finally {
			MaxWorld.stop(server);
		}

		check(helper, !MaxWorld.on(server), "it's off");
		check(helper, WorldTiers.floor(server) == floor, "the world's floor is back (got %s, was %s)", WorldTiers.floor(server), floor);
		check(helper, WorldTiers.progress(player).unlocked() == start.unlocked(), "the player's opened tier is back (got %s)", WorldTiers.progress(player));
		check(helper, Knowledge.level(player) == 5 && WorldTiers.progress(player).has(WorldTiers.Progress.FORGED),
			"what was gained while it was on stays (got %s)", WorldTiers.progress(player));
		check(helper, WorldTiers.of(player) == WorldTiers.Tier.BORDERLANDS, "the player is back in Borderlands (got %s)", WorldTiers.of(player));
		check(helper, !player.hasAttached(MaxWorld.BEFORE), "nothing is left kept on the player");
		check(helper, !MaxWorld.stop(server), "turning it off again reports it was off");
		// (gone from the server: this batch can come first, and the tests after it shouldn't start with someone already on)
		server.getPlayerList().remove(player);
		helper.succeed();
	}
}
