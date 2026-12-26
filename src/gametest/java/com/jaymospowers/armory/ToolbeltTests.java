package com.jaymospowers.armory;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Tab's way into and out of combat mode, the belt's side: what comes to hand and what goes back. */
public final class ToolbeltTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void holds(GameTestHelper helper, ServerPlayer player, Item main, Item off, String when) {
		check(helper, player.getMainHandItem().is(main) && player.getOffhandItem().is(off),
			when + ": holds " + player.getMainHandItem() + " and " + player.getOffhandItem());
	}

	private static ServerPlayer player(GameTestHelper helper, Item main, Item off) {
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "belt"));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
		return player;
	}

	@GameTest
	public void tabPutsAwayAndDrawsSwordAndShield(GameTestHelper helper) {
		ServerPlayer player = player(helper, Items.IRON_SWORD, Items.SHIELD);
		for (int i = 0; i < 3; i++) {
			Toolbelt.pick(player, Toolbelt.HANDS);
			holds(helper, player, Items.AIR, Items.AIR, "sheathed");
			Toolbelt.pick(player, Toolbelt.DRAW);
			holds(helper, player, Items.IRON_SWORD, Items.SHIELD, "drawn");
		}
		check(helper, Toolbelt.all(player).stream().allMatch(ItemStack::isEmpty), "something was left on the belt too");
		helper.succeed();
	}

	@GameTest
	public void tabKeepsTheWeaponInHand(GameTestHelper helper) {
		ServerPlayer player = player(helper, Items.IRON_AXE, Items.AIR);
		Toolbelt.pick(player, Toolbelt.DRAW);
		holds(helper, player, Items.IRON_AXE, Items.AIR, "nothing on the belt");
		// a sword on the belt stays there while an axe is held
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		Toolbelt.pick(player, 0);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
		Toolbelt.pick(player, Toolbelt.DRAW);
		holds(helper, player, Items.IRON_AXE, Items.AIR, "a sword on the belt");
		helper.succeed();
	}

	@GameTest
	public void tabTradesAToolForTheWeaponAndHangsNothingOnAnEmptyBelt(GameTestHelper helper) {
		ServerPlayer player = player(helper, Items.IRON_PICKAXE, Items.TORCH);
		Toolbelt.pick(player, Toolbelt.DRAW);
		holds(helper, player, Items.IRON_PICKAXE, Items.TORCH, "an empty belt");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		Toolbelt.pick(player, 1);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		Toolbelt.pick(player, Toolbelt.DRAW);
		holds(helper, player, Items.IRON_SWORD, Items.TORCH, "a sword on the belt");
		check(helper, Toolbelt.all(player).get(1).is(Items.IRON_PICKAXE), "the pickaxe didn't go in the sword's place");
		helper.succeed();
	}
}
