package com.jaymospowers.power.wind;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** The Whole Sky ({@link WindWholeSky}): how hard it strikes, and whose it is. */
public final class WindWholeSkyTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itStrikesHardestInTheMiddle(GameTestHelper helper) {
		check(helper, WindWholeSky.damage(0.0) == WindWholeSky.DAMAGE && WindWholeSky.damage(4.0) == WindWholeSky.DAMAGE, "all of it in the middle");
		float half = WindWholeSky.damage(WindWholeSky.RADIUS / 2.0);
		check(helper, half > 0.0F && half < WindWholeSky.DAMAGE / 2.0F, "far less half way out: %s", half);
		check(helper, WindWholeSky.damage(WindWholeSky.RADIUS) == 0.0F && WindWholeSky.damage(WindWholeSky.RADIUS * 2.0) == 0.0F, "nothing at the edge or past it");
		helper.succeed();
	}

	@GameTest
	public void itIsTheStormbornsAndATapIsTheLance(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "wind", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		boolean[] tapped = new boolean[1];
		check(helper, !GodTier.earned(player, WindWholeSky.MOVE), "not for any Wind Control");
		player.setShiftKeyDown(true);
		check(helper, !WindWholeSky.key(player, true, () -> tapped[0] = true) && WindPower.INSTANCE.ultimateHeld(player), "so their C is as it was");
		player.setGameMode(GameType.CREATIVE);
		check(helper, !WindPower.INSTANCE.ultimateHeld(player), "one who has it charges it, not the Lance");
		check(helper, WindWholeSky.key(player, true, () -> tapped[0] = true) && WindWholeSky.key(player, false, () -> tapped[0] = true), "and it answers the key");
		check(helper, tapped[0] && !WindWholeSky.busy(player), "but a tap is the Lance");
		player.setShiftKeyDown(false);
		WindWholeSky.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
