package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The web coming in over low ground ({@link WebGroundClear}), and a Zip on the danger sense's tingle ({@link WebSenseCue}). */
public final class WebSwingHelpsTests {
	@GameTest
	public void theRopeComesInOverLowGround(GameTestHelper helper) {
		Vec3 anchor = new Vec3(0.0, 20.0, 0.0);
		double clear = WebGroundClear.rope(anchor, 10.0, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(clear == 10.0, "high over the ground nothing changes: " + clear);
		double in = WebGroundClear.rope(anchor, 19.5, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(Math.abs(20.0 - in - 1.2 - WebGroundClear.CLEAR) < 1.0E-6, "just enough to clear it: " + in);
		double side = WebGroundClear.rope(anchor, 19.5, 1.2, 8.0, 0.0, 0.0, 3.0);
		helper.assertTrue(side > in && side <= 19.5, "less off to the side, where the arc is higher: " + side);
		double low = WebGroundClear.rope(new Vec3(0.0, 1.5, 0.0), 6.0, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(low == 6.0, "an anchor too low to help is left alone: " + low);
		helper.succeed();
	}

	@GameTest
	public void aZipOnTheTingleMakesTheBlowMiss(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Mob foe = PowerFightTests.target(helper, 1.6);
		long now = helper.getLevel().getGameTime();
		player.setAttached(WebSenseCue.CUE, now - WebSenseCue.WINDOW - 5);
		WebSenseCue.take(player);
		helper.assertTrue(!WebSenseCue.slipping(player), "long after the tingle a zip is only a zip");
		player.setAttached(WebSenseCue.CUE, now);
		helper.assertTrue(!WebSenseCue.slipping(player), "the tingle alone dodges nothing");
		WebSenseCue.take(player);
		helper.assertTrue(WebSenseCue.slipping(player), "a zip right on it does");
		helper.assertTrue(WebAscension.slip(player, helper.getLevel().damageSources().mobAttack(foe), false), "and the blow misses");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
