package com.jaymospowers.power.gravity;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Stonewings ({@link GravityStonewings}): how hard it lands, whose it is, and that no flight is left behind. */
public final class GravityStonewingsTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itIsTwiceTheMeteorInTheMiddle(GameTestHelper helper) {
		check(helper, GravityStonewings.damage(0.0) == GravityStonewings.DAMAGE && GravityStonewings.DAMAGE >= 100.0F, "about twice the Meteor: %s", GravityStonewings.damage(0.0));
		check(helper, GravityStonewings.damage(GravityStonewings.RADIUS) == 0.0F, "nothing at the edge");
		helper.succeed();
	}

	@GameTest
	public void itIsTheSylvansAndLeavesNoFlight(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "gravity", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		check(helper, !GodTier.earned(player, GravityStonewings.MOVE), "not for any Gravity");
		GravityStonewings.MOVE.cast().go(player, player.position(), false);
		check(helper, GravityStonewings.out(player) && GravityStonewings.MOVE.running().test(player), "they rise, and nothing hurts them as they do");
		player.getAbilities().mayfly = true;
		player.getAbilities().flying = true;
		GravityStonewings.lost(player);
		check(helper, !GravityStonewings.out(player) && !player.getAbilities().mayfly && !player.getAbilities().flying, "gone, and the flight with them");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
