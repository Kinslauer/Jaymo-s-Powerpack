package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.ShutSky;
import com.jaymoskingdoms.night.vampires.Vampires;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.GameType;

/** Vampires under a shut sky: what's asked of Powers is there, and nothing's changed while the sky is open. */
public final class ShutSkyTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void whatIsAskedOfPowersIsThere(final GameTestHelper helper) {
		check(helper, ShutSky.linked(), "the sky, its holes and the King should all be found");
		check(helper, ShutSky.over(helper.getLevel().getServer()) == 0.0F && !ShutSky.shut(helper.getLevel().getServer()), "and nothing's over the sky");
		check(helper, Vampires.about(helper.getLevel().getServer(), 18_000L) && !Vampires.about(helper.getLevel().getServer(), 6_000L), "so they go about by night, and not at noon");
		helper.succeed();
	}

	@GameTest
	public void nobodyPaysUnderAnOpenSky(final GameTestHelper helper) {
		final var player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Villager by = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 2, 2));
		final float full = player.getMaxHealth();
		ShutSky.pays(player, by);
		check(helper, !ShutSky.paid(player) && player.getMaxHealth() == full, "there's no bargain with the sun out");
		by.discard();
		player.discard();
		helper.succeed();
	}
}
