package com.jaymospowers.power.web;

import com.jaymospowers.fight.Fists;
import com.jaymospowers.fight.PowerFightTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Webbed Fists in combat mode: the core's string is the jab, the kick, the uppercut and the crush, each landing with its rider. */
public final class WebFistStringTests {
	@GameTest
	public void theStringIsTheWebbedBlows(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		WebStrength.fists(player);
		helper.assertTrue(WebStrength.fistsOn(player), "the fists are webbed");
		Mob foe = PowerFightTests.target(helper, 1.4);
		List<Integer> thrown = PowerFightTests.string(helper, player, foe, 4);
		helper.assertTrue(thrown.equals(List.of(0, Fists.FRONT_KICK, 3, Fists.DOUBLE_PALM)), "jab, kick, uppercut, crush: " + thrown);
		helper.assertTrue(foe.getHealth() < foe.getMaxHealth() && foe.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "they land, and stick");
		helper.assertTrue(player.getAttached(WebPower.POSE) == null, "no old pose is drawn over the core's");
		foe.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
