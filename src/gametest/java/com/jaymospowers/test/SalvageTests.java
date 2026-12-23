package com.jaymospowers.test;

import com.jaymospowers.bits.Deconstruct;
import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;

/**
 * Andy's salvage picks (2026-12-23, Salvage Workbench cross-reference): Deconstruct takes apart things made more than one
 * way (by the cheapest), dyed things (back to the undyed one), stonecutter pieces (their share of the block), smithing
 * work (base and addition), and found things named in a data file; raw logs and stone stay whole; enchantments come off
 * onto a plain book from the pack.
 */
public final class SalvageTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static double total(final Map<Item, Double> parts) {
		return parts.values().stream().mapToDouble(Double::doubleValue).sum();
	}

	@GameTest
	public void stonecutPiecesGiveTheirShare(final GameTestHelper helper) {
		final Map<Item, Double> slab = Deconstruct.parts(Items.STONE_BRICK_SLAB);
		check(helper, Math.abs(total(slab) - 0.5) < 1.0E-6, "a stone brick slab should give half a block, gives %s", slab);
		final Map<Item, Double> stairs = Deconstruct.parts(Items.STONE_BRICK_STAIRS);
		check(helper, Math.abs(total(stairs) - 1.0) < 1.0E-6, "stone brick stairs should give one block (stonecutter), give %s", stairs);
		helper.succeed();
	}

	@GameTest
	public void smithingGivesBaseAndAddition(final GameTestHelper helper) {
		final Map<Item, Double> sword = Deconstruct.parts(Items.NETHERITE_SWORD);
		check(helper, sword.containsKey(Items.NETHERITE_INGOT), "a netherite sword should give its netherite ingot back, gives %s", sword);
		check(helper, !sword.containsKey(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), "the smithing template is used up, not given back: %s", sword);
		helper.succeed();
	}

	@GameTest
	public void dyedGivesTheUndyed(final GameTestHelper helper) {
		final Map<Item, Double> box = Deconstruct.parts(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("red_shulker_box")));
		check(helper, box.equals(Map.of(Items.SHULKER_BOX, 1.0)), "a red shulker box should give a plain one, gives %s", box);
		helper.succeed();
	}

	@GameTest
	public void rawStaysWhole(final GameTestHelper helper) {
		for (final Item raw : new Item[] {Items.OAK_LOG, Items.STONE, Items.COBBLESTONE, Items.BASALT}) {
			check(helper, Deconstruct.parts(raw).isEmpty(), "%s should not come apart, gives %s", raw, Deconstruct.parts(raw));
		}
		check(helper, Deconstruct.parts(Items.IRON_BLOCK).isEmpty(), "storage blocks stay to the grid");
		helper.succeed();
	}

	@GameTest
	public void dataFilesName(final GameTestHelper helper) {
		final Map<Item, Double> totem = Deconstruct.parts(Items.TOTEM_OF_UNDYING);
		check(helper, totem.equals(Map.of(Items.GOLD_NUGGET, 4.0)), "the test data file should give a totem 4 gold nuggets, gives %s", totem);
		helper.succeed();
	}

	/** Found gear with no recipe of its own comes apart as the pack's salvage files say. */
	@GameTest
	public void foundGearComesApart(final GameTestHelper helper) {
		final Map<Item, Double> sword = Deconstruct.parts(Items.DIAMOND_SWORD);
		check(helper, sword.equals(Map.of(Items.DIAMOND, 2.0, Items.STICK, 1.0)), "a diamond sword should give 2 diamonds and a stick, gives %s", sword);
		final Map<Item, Double> claymore = Deconstruct.parts(BuiltInRegistries.ITEM.getValue(Identifier.parse("jaymospowers:diamond_claymore")));
		check(helper, claymore.equals(Map.of(Items.DIAMOND, 5.0, Items.STICK, 1.0)), "a diamond claymore should give 5 diamonds and a stick, gives %s", claymore);
		check(helper, Deconstruct.parts(Items.HEAVY_CORE).isEmpty(), "a heavy core stays whole");
		helper.succeed();
	}

	@GameTest
	public void enchantmentsGoOntoABook(final GameTestHelper helper) {
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "salvager"));
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		final ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
		sword.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 3);
		player.getInventory().setItem(0, sword);
		player.getInventory().setItem(1, new ItemStack(Items.BOOK, 2));
		// hotbar slot 0 is the inventory screen's slot 36; an enchanted thing asks first, so pull twice
		Deconstruct.pull(player, player.inventoryMenu.getSlot(36), false);
		Deconstruct.pull(player, player.inventoryMenu.getSlot(36), false);
		check(helper, !player.getInventory().getItem(0).is(Items.NETHERITE_SWORD), "the sword should have come apart");
		int books = 0;
		boolean sharp = false;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			final ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.BOOK)) {
				books += stack.getCount();
			}
			if (stack.is(Items.ENCHANTED_BOOK)) {
				sharp = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).size() == 1;
			}
		}
		check(helper, books == 1, "one plain book should be used up, %s left", books);
		check(helper, sharp, "an enchanted book with the sword's Sharpness should come back");
		helper.succeed();
	}
}
