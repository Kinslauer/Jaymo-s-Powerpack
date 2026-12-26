package com.jaymospowers.core.wounds;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Arrows a player pulls out of themselves: a skeleton's out of its quiver ({@link BrittleArrows}) always snaps, any other mostly doesn't. */
public final class PulledArrowTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** One arrow into {@code player} and pulled out with care: how many arrows they have after. */
	private static int pulled(final GameTestHelper helper, final ServerPlayer player, final boolean brittle) {
		final Arrow arrow = new Arrow(EntityTypes.ARROW, helper.getLevel());
		if (brittle) {
			arrow.addTag(BrittleArrows.TAG);
		}
		player.setHealth(player.getMaxHealth());
		player.setArrowCount(1);
		BrittleArrows.wentIn(player, arrow);
		TakenCare.pullOwn(player, true);
		check(helper, player.getArrowCount() == 0, "it's out");
		return player.getInventory().countItem(Items.ARROW);
	}

	@GameTest
	public void aQuiversArrowAlwaysSnaps(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		for (int i = 0; i < 12; i++) {
			check(helper, pulled(helper, player, true) == 0, "an arrow out of a quiver never comes out whole");
		}
		int whole = 0;
		for (int i = 0; i < 12; i++) {
			whole = pulled(helper, player, false);
		}
		check(helper, whole > 0, "other arrows still do");
		player.discard();
		helper.succeed();
	}
}
