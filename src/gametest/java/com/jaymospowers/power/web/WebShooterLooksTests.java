package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Web shooters' shapes and dyes from the Costume Table ({@link WebShooterLooks}): what they take, and that they stay with the pair. */
public final class WebShooterLooksTests {
	@GameTest
	public void aLookTakesItsPriceAndStaysWithThePair(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		int red = WebShooterLooks.of(WebShooterLooks.Shape.BRACER, DyeColor.RED);
		helper.assertTrue(!WebShooterLooks.fit(player, red), "no pair, nothing to fit");
		player.getInventory().add(new ItemStack(WebShooters.SHOOTER));
		helper.assertTrue(!WebShooterLooks.fit(player, red), "nothing to pay with");
		player.getInventory().add(new ItemStack(Items.IRON_NUGGET, WebShooterLooks.NUGGETS + 1));
		player.getInventory().add(new ItemStack(Items.DYE.pick(DyeColor.RED)));
		helper.assertTrue(WebShooterLooks.fit(player, red), "a carried pair takes the look");
		helper.assertTrue(player.getInventory().countItem(Items.IRON_NUGGET) == 1 && player.getInventory().countItem(Items.DYE.pick(DyeColor.RED)) == 0,
			"for two nuggets and the dye");
		ItemStack pair = ItemStack.EMPTY;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			pair = stack.is(WebShooters.SHOOTER) ? stack : pair;
		}
		WebShooters.putOn(player, pair);
		helper.assertTrue(WebShooters.worn(player).look() == red, "strapped on, it shows");
		player.getInventory().add(new ItemStack(WebShooters.CARTRIDGE));
		helper.assertTrue(WebShooters.fire(player, WebNet.MAIN, false) && WebShooters.worn(player).look() == red, "loading and firing keep it");
		helper.assertTrue(WebShooterLooks.fit(player, WebShooterLooks.of(WebShooterLooks.Shape.BRACER, null)), "back to bare steel is free");
		helper.assertTrue(WebShooterLooks.dye(WebShooters.worn(player).look()) == null
			&& WebShooterLooks.shape(WebShooters.stack(player).get(WebShooters.LOAD).look()) == WebShooterLooks.Shape.BRACER, "and off again as they are");
		helper.assertTrue(WebShooterLooks.shape(15) == WebShooterLooks.Shape.CUFF && WebShooterLooks.dye(16 * 99) == null, "nonsense is the plain cuff");
		player.removeAttached(WebShooters.WORN);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
