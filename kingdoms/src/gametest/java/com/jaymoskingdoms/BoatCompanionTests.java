package com.jaymoskingdoms;

import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;

/** Game tests for who climbs into the back of a nanite boat form (see {@link Followers#ridesAlong}). */
public final class BoatCompanionTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void onlyWhoeverIsWithYouRidesAlong(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		check(helper, !Followers.ridesAlong(v, player), "a stranger stays ashore");
		v.setAttached(Followers.ORDER, new Followers.Order(Followers.FIGHT, player.getUUID(), helper.getLevel().getGameTime()));
		check(helper, Followers.ridesAlong(v, player), "one you told to fight at your side comes along");
		v.setAttached(Followers.ORDER, new Followers.Order(Followers.HOLD, player.getUUID(), helper.getLevel().getGameTime()));
		check(helper, !Followers.ridesAlong(v, player), "one you told to hold their ground doesn't");
		player.discard();
		v.discard();
		helper.succeed();
	}
}
