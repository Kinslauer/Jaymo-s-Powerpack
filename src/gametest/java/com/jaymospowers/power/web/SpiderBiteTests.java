package com.jaymospowers.power.web;

import com.jaymospowers.core.Affinity;
import com.jaymospowers.core.AwakeningDeeds;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The slow bite ({@link SpiderBite}), and the trace a symbiote leaves ({@link WebSymbioteTrace}). */
public final class SpiderBiteTests {
	/** A powerless player who would awaken Web. */
	private static ServerPlayer slinger(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		player.removeAttached(Powers.POWER);
		player.setAttached(Affinity.INHERITED, com.jaymospowers.JaymosPowers.id("web"));
		return player;
	}

	@GameTest
	public void theBiteTakesItsTimeAndWakesWeb(GameTestHelper helper) {
		ServerPlayer player = slinger(helper);
		helper.assertTrue(AwakeningDeeds.would(player, "web"), "Web is theirs to wake");
		helper.assertTrue(SpiderBite.bite(player), "the bite takes");
		helper.assertTrue(!SpiderBite.bite(player), "and a second does nothing more");
		helper.assertTrue(Powers.of(player) == null, "nothing wakes yet");
		SpiderBite.tick(player, SpiderBite.SENSES - 1);
		helper.assertTrue(!SpiderBite.sensing(player), "only a fever at first");
		SpiderBite.tick(player, SpiderBite.SENSES);
		helper.assertTrue(SpiderBite.sensing(player) && Powers.of(player) == null, "then the hands and the ears");
		SpiderBite.tick(player, SpiderBite.TURNS);
		helper.assertTrue(Powers.has(player, WebPower.INSTANCE), "then the power");
		helper.assertTrue(!player.hasAttached(SpiderBite.BITTEN) && !SpiderBite.sensing(player), "and the bite is done");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void lightningWakesATraceWhite(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		helper.assertTrue(!WebSymbioteTrace.struck(player), "nothing in them, nothing wakes");
		WebSymbiote.bond(player, player.position(), WebSymbioteStrain.BLACK);
		helper.assertTrue(!WebSymbioteTrace.struck(player), "nor while one has them");
		WebSymbiote.reject(player);
		helper.assertTrue(WebSymbioteTrace.carrying(player), "shaken off, it leaves a trace");
		helper.assertTrue(WebSymbioteTrace.struck(player), "which lightning wakes");
		helper.assertTrue(WebSymbiote.isBonded(player) && WebSymbiote.state(player).kind() == WebSymbioteStrain.WHITE, "as the white one");
		helper.assertTrue(!WebSymbioteTrace.carrying(player), "and it's spent");
		WebSymbiote.reject(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
