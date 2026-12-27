package com.jaymospowers.power.xenoform;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** An alien's blow out of a dash carries it its own way; a blow standing still doesn't. */
public final class XenoLungeTests {
	@GameTest
	public void aBlowOutOfADashIsTheAliensOwn(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		for (boolean dashed : new boolean[] {true, false}) {
			ServerPlayer player = PowerFightTests.holder(helper, "xenoform", ItemStack.EMPTY);
			XenoformPower.live(player).form = XenoForms.all().stream().filter(form -> form.id.equals("gorger")).findFirst().orElseThrow();
			Mob foe = PowerFightTests.target(helper, 4.5);
			if (dashed) {
				PowerFightTests.dash(helper, player, 0.0F);
			}
			player.setDeltaMovement(0.0, 0.0, 0.0);
			helper.assertTrue(PowerFightTests.press(player) >= 0, "the blow is thrown");
			helper.assertTrue(player.getDeltaMovement().z > 0.3 == dashed, "dashed " + dashed + ": " + player.getDeltaMovement());
			foe.discard();
			XenoformPower.live(player).form = null;
			PowerFightTests.gone(helper, player);
		}
		helper.succeed();
	}
}
