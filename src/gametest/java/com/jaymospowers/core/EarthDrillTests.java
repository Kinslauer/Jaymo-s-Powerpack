package com.jaymospowers.core;

import com.jaymospowers.fight.PowerFightTests;
import com.jaymospowers.power.xenoform.forms.ultimate.Worldmaw;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Deepbore ({@link EarthDrill}): how hard it is, what feeds it, the shaft it bores, and that a spell of it waits to be answered. */
public final class EarthDrillTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itIsTwiceTheMeteorInTheMiddle(GameTestHelper helper) {
		float all = EarthDrill.damage(0.0) + EarthDrill.GRINDS * EarthDrill.GRIND_DAMAGE;
		check(helper, all >= 100.0F && all <= 130.0F, "about twice the Meteor in all: %s", all);
		check(helper, EarthDrill.damage(EarthDrill.RADIUS) == 0.0F, "nothing at the edge");
		check(helper, EarthDrill.GRINDS * EarthDrill.GRIND_EVERY <= EarthDrill.GRIND, "every grind while it grinds");
		check(helper, EarthDrill.fed(0) < 1.0F && EarthDrill.fed(Worldmaw.GUT_MAX) > 1.0F && EarthDrill.fed(9999) == EarthDrill.fed(Worldmaw.GUT_MAX), "the gut feeds it, and no further than full");
		helper.succeed();
	}

	@GameTest
	public void theShaftNarrowsToItsPoint(GameTestHelper helper) {
		List<BlockPos> shaft = EarthDrill.shaft(new BlockPos(0, 64, 0));
		int top = 0, bottom = 0, lowest = 64;
		for (BlockPos pos : shaft) {
			lowest = Math.min(lowest, pos.getY());
		}
		for (BlockPos pos : shaft) {
			top += pos.getY() == 64 ? 1 : 0;
			bottom += pos.getY() == lowest ? 1 : 0;
		}
		check(helper, top > bottom && bottom >= 1 && shaft.size() < 500, "wide at the top (%s), a point at the foot (%s), and no more than a tick can bear (%s)", top, bottom, shaft.size());
		helper.succeed();
	}

	@GameTest
	public void asASpellItWaitsToBeAnswered(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "xenoform", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		check(helper, !GodTier.spellReady(player, "deepbore"), "not before it has come to them");
		player.setGameMode(GameType.CREATIVE);
		check(helper, GodTier.spellReady(player, "deepbore") && !GodTier.spellReady(player, "no_such"), "in creative at once, and only what there is");
		player.setGameMode(GameType.SURVIVAL);
		LastAnswer.first(player, "deepbore");
		check(helper, GodTier.spellReady(player, "deepbore"), "and at will after it has");
		EarthDrill.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
