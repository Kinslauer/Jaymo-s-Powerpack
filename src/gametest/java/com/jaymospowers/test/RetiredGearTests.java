package com.jaymospowers.test;

import com.jaymospowers.armory.RetiredGear;
import com.jaymospowers.tinkering.smithing.NoDiamondGear;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** No diamond blades anywhere ({@link RetiredGear}): not in loot, trades, mobs' hands or recipes, and an old one turns to iron. */
public final class RetiredGearTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ItemStack old(GameTestHelper helper) {
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		sword.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 4);
		sword.set(DataComponents.CUSTOM_NAME, Component.literal("Dana's"));
		sword.setDamageValue(sword.getMaxDamage() / 2);
		return sword;
	}

	private static boolean carriedOver(GameTestHelper helper, ItemStack iron) {
		return iron.is(Items.IRON_SWORD) && iron.getHoverName().getString().equals("Dana's")
			&& iron.getEnchantments().getLevel(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS)) == 4
			&& Math.abs(iron.getDamageValue() - iron.getMaxDamage() / 2) <= 1;
	}

	@GameTest
	public void anOldOneTurnsToIron(GameTestHelper helper) {
		ItemStack iron = RetiredGear.replacement(old(helper));
		check(helper, iron != null && carriedOver(helper, iron), "its name, enchantment and share of wear stay: %s", iron);
		check(helper, RetiredGear.replacement(new ItemStack(Items.DIAMOND_AXE)) == null && RetiredGear.replacement(new ItemStack(Items.NETHERITE_SWORD)) == null,
			"nothing else changes");
		helper.succeed();
	}

	@GameTest
	public void noMobHoldsOne(GameTestHelper helper) {
		var zombie = EntityTypes.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		zombie.setItemSlot(EquipmentSlot.MAINHAND, old(helper));
		zombie.snapTo(helper.absolutePos(new BlockPos(1, 2, 1)), 0.0F, 0.0F);
		helper.getLevel().addFreshEntity(zombie);
		check(helper, carriedOver(helper, zombie.getMainHandItem()), "a mob comes into the world with iron: %s", zombie.getMainHandItem());
		zombie.discard();
		helper.succeed();
	}

	@GameTest
	public void noLootTableGivesOne(GameTestHelper helper) {
		var level = helper.getLevel();
		int swords = 0;
		for (String table : List.of("chests/end_city_treasure", "chests/bastion_treasure")) {
			LootTable loot = level.getServer().reloadableRegistries()
				.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(table)));
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(net.minecraft.world.phys.Vec3.ZERO))
				.create(LootContextParamSets.CHEST);
			for (int i = 0; i < 300; i++) {
				for (ItemStack stack : loot.getRandomItems(params)) {
					check(helper, !stack.is(Items.DIAMOND_SWORD), "%s gave a diamond sword", table);
					swords += stack.is(Items.IRON_SWORD) ? 1 : 0;
				}
			}
		}
		check(helper, swords > 0, "the swords those chests held come out iron");
		helper.succeed();
	}

	@GameTest
	public void noTraderSellsOne(GameTestHelper helper) {
		MerchantOffers offers = new MerchantOffers();
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 8), Optional.empty(), old(helper), 1, 3, 30, 0.2F, 2));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 4), new ItemStack(Items.BREAD), 5, 1, 0.05F));
		NoDiamondGear.swap(offers);
		MerchantOffer sword = offers.getFirst();
		check(helper, carriedOver(helper, sword.getResult()) && sword.getUses() == 1 && sword.getMaxUses() == 3 && sword.getXp() == 30 && sword.getDemand() == 2
			&& sword.getItemCostA().count() == 8, "the same offer, for an iron sword");
		check(helper, offers.get(1).getResult().is(Items.BREAD), "other offers stay");
		helper.succeed();
	}

	/** Every diamond blade becomes the iron one of its own kind; what isn't a blade, and Sora's Dagger, stay. */
	@GameTest
	public void everyBladeHasItsIron(GameTestHelper helper) {
		for (String id : List.of("jaymospowers:diamond_longsword", "jaymospowers:diamond_claymore", "jaymospowers:diamond_broadsword", "jaymospowers:diamond_saber",
			"jaymospowers:diamond_rapier", "jaymospowers:diamond_dagger", "jaymospowers:diamond_glaive", "weaponmod:katana.diamond", "weaponmod:knife.diamond",
			"rogues:diamond_dagger", "rogues:diamond_glaive", "magistuarmory:diamond_estoc", "vanillaconstructs:diamond_dagger")) {
			var blade = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
			if (blade.isPresent()) {
				ItemStack iron = RetiredGear.replacement(new ItemStack(blade.get()));
				String made = iron == null ? "nothing" : BuiltInRegistries.ITEM.getKey(iron.getItem()).toString();
				check(helper, made.equals(id.replace("diamond", "iron")), "%s becomes %s", id, made);
			}
		}
		for (String id : List.of("jaymospowers:soras_dagger_diamond", "jaymospowers:diamond_lance", "minecraft:diamond_axe", "minecraft:diamond_pickaxe", "minecraft:diamond")) {
			check(helper, !RetiredGear.retired(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))), "%s stays", id);
		}
		RetiredGear.replaced().forEach((old, now) -> check(helper, !BuiltInRegistries.ITEM.getKey(now).getPath().contains("diamond"), "%s becomes %s", old, now));
		helper.succeed();
	}

	@GameTest
	public void noRecipeMakesOrNeedsOne(GameTestHelper helper) {
		var level = helper.getLevel();
		var context = net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(level);
		java.util.Set<net.minecraft.world.item.Item> made = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		java.util.Set<String> wrong = new java.util.TreeSet<>();
		for (var recipe : level.getServer().getRecipeManager().getRecipes()) {
			String id = recipe.id().identifier().toString();
			for (var display : recipe.value().display()) {
				for (ItemStack result : display.result().resolveForStacks(context)) {
					made.add(result.getItem());
					if (RetiredGear.retired(result)) {
						wrong.add(id);
					}
				}
			}
			for (var part : recipe.value().placementInfo().ingredients()) {
				if (part.items().allMatch(item -> RetiredGear.retired(item.value()))) {
					wrong.add(id);
				}
			}
		}
		check(helper, wrong.isEmpty(), "these make or need a diamond blade: %s", wrong);
		for (String id : List.of("jaymospowers:netherite_longsword", "jaymospowers:netherite_rapier", "weaponmod:katana.netherite", "weaponmod:knife.netherite",
			"rogues:netherite_dagger", "rogues:netherite_glaive", "magistuarmory:netherite_estoc")) {
			var blade = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
			check(helper, blade.isEmpty() || made.contains(blade.get()), "%s can still be smithed", id);
		}
		var netherite = level.getServer().getRecipeManager().getRecipeFor(RecipeType.SMITHING, new SmithingRecipeInput(
			new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.NETHERITE_INGOT)), level);
		check(helper, netherite.isPresent(), "a netherite sword is smithed from an iron one");
		helper.succeed();
	}
}
