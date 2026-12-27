package com.jaymospowers.power.zfighter;

import com.jaymospowers.fight.PowerFightTests;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A Z Fighter's bare guard on the fight core: ki for a block, ki from a parry, and Full Counter, which lets the blow in to turn it back. */
public final class ZFighterCoreGuardTests {
	@GameTest
	public void kiPaysForTheBlockAndAParryGivesIt(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY), foe = PowerFightTests.rival(helper);
		ZFighterPower.Live live = ZFighterPower.live(player);
		live.ki = 50.0F;
		int stamina = Feathers.view(player).feathers();
		helper.assertTrue(PowerFightTests.meets(helper, player, foe, 20), "blocked");
		helper.assertTrue(live.ki < 50.0F && Feathers.view(player).feathers() == stamina, "the block took ki, not stamina: " + live.ki);
		PowerFightTests.gone(helper, player);
		PowerFightTests.pass(helper, 60, foe);

		ServerPlayer other = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		live = ZFighterPower.live(other);
		live.ki = 0.0F;
		helper.assertTrue(PowerFightTests.meets(helper, other, foe, 2), "parried");
		helper.assertTrue(live.ki > 0.0F, "the parry gave ki: " + live.ki);
		helper.assertTrue(live.counterUntil <= other.level().getGameTime(), "and the core's riposte stands for his old counter");
		PowerFightTests.gone(helper, other);
		PowerFightTests.pass(helper, 60, foe);
		helper.succeed();
	}

	@GameTest
	public void fullCounterLetsTheBlowIn(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY), foe = PowerFightTests.rival(helper);
		ZFighterFullCounter.open(player);
		helper.assertTrue(!PowerFightTests.meets(helper, player, foe, 20), "the guard lets it by, for the counter to take");
		ZFighterFullCounter.forget(player);
		PowerFightTests.gone(helper, player);
		PowerFightTests.pass(helper, 60, foe);
		helper.succeed();
	}
}
