package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Andy's salvage picks (2026-12-23): a town smith takes a whole stack apart for a few copper bits and keeps a cut
 * ({@link SmithTakesApart}, with Jaymo's Powers' Deconstruct): 50 cobblestone stairs (cut one from a block) give 36
 * cobblestone back at the smith's share less the cut, for 5 bits; with no coin nothing is taken.
 */
public final class SmithTakesApartTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static int count(final ServerPlayer player, final Item item) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(item)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	private static ServerPlayer customer(final GameTestHelper helper, final int bits) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		player.getInventory().setItem(player.getInventory().getSelectedSlot(), new ItemStack(Items.COBBLESTONE_STAIRS, 50));
		if (bits > 0) {
			player.getInventory().setItem(9, new ItemStack(Currency.BIT.item(), bits));
		}
		return player;
	}

	@GameTest
	public void smithTakesAStackApartForCoppers(final GameTestHelper helper) {
		check(helper, SmithTakesApart.can(new ItemStack(Items.COBBLESTONE_STAIRS)), "the smith should know cobblestone stairs (Powers' Deconstruct)");
		final Villager smith = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
		final ServerPlayer player = customer(helper, 10);
		SmithTakesApart.serve(player, smith);
		check(helper, count(player, Items.COBBLESTONE_STAIRS) == 0, "the stairs should be taken, %s left", count(player, Items.COBBLESTONE_STAIRS));
		check(helper, count(player, Items.COBBLESTONE) == 36, "50 stairs at the smith's share less the cut should give 36 cobblestone, gave %s", count(player, Items.COBBLESTONE));
		check(helper, count(player, Currency.BIT.item()) == 10 - SmithTakesApart.bits(50), "the work should cost %s bits, %s left of 10", SmithTakesApart.bits(50), count(player, Currency.BIT.item()));
		helper.succeed();
	}

	@GameTest
	public void noCoinNoWork(final GameTestHelper helper) {
		final Villager smith = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 1));
		final ServerPlayer player = customer(helper, 0);
		SmithTakesApart.serve(player, smith);
		check(helper, count(player, Items.COBBLESTONE_STAIRS) == 50, "with no coin the stairs should stay, %s left", count(player, Items.COBBLESTONE_STAIRS));
		check(helper, count(player, Items.COBBLESTONE) == 0, "with no coin nothing comes back");
		helper.succeed();
	}
}
