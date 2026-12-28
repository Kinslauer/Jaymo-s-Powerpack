package com.jaymoskingdoms;

import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** The water and medicine people carry and drink ({@link PackWater}), and what chests hold of it ({@link SurvivalLoot}). */
public final class PackWaterTests {
	private static void check(GameTestHelper helper, boolean value, String what, Object... args) {
		if (!value) {
			throw helper.assertionException(what, args);
		}
	}

	private static int sips(Villager v) {
		int sips = 0;
		for (int i = 0; i < v.getInventory().getContainerSize(); i++) {
			sips += KitchenCompat.waterskinSips(v.getInventory().getItem(i));
		}
		return sips;
	}

	/** A townsman has a full waterskin in their pack, lifts it to drink, puts it away a sip lighter, and isn't stocked twice a day. */
	@GameTest(maxTicks = 100)
	public void villagerDrinksFromTheirSkin(GameTestHelper helper) {
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Villager v = (Villager) helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2));
		PackWater.stock(helper.getLevel(), v);
		int full = sips(v);
		check(helper, full >= 2, "no filled waterskin in the pack (%s sips)", full);
		check(helper, PackWater.drink(helper.getLevel(), v), "had water but didn't drink");
		check(helper, HandProps.prop(v.getOffhandItem()) && v.isUsingItem(), "nothing lifted to drink");
		helper.runAfterDelay(PackWater.DRINK_TICKS + 10, () -> {
			// (a townsman may since have been handed something else of the town's to hold, such as an umbrella)
			check(helper, !v.isUsingItem() && !HandProps.prop(v.getOffhandItem()), "still holding the drink: %s", v.getOffhandItem());
			check(helper, sips(v) == full - 1, "%s sips left of %s", sips(v), full);
			PackWater.stock(helper.getLevel(), v);
			check(helper, sips(v) == full - 1, "filled twice in a day");
			helper.succeed();
		});
	}

	/** Chests hold filled skins, bottles and medicine now and then, the bonus chest always; nothing but chests does. */
	@GameTest(maxTicks = 20)
	public void chestsHoldWaterAndMedicine(GameTestHelper helper) {
		RandomSource random = RandomSource.create(7L);
		int skins = 0, bottles = 0, medicine = 0, bare = 0;
		for (int i = 0; i < 2000; i++) {
			var found = SurvivalLoot.roll("chests/simple_dungeon", random);
			bare += found.isEmpty() ? 1 : 0;
			for (ItemStack stack : found) {
				if (KitchenCompat.waterskin(stack)) {
					check(helper, KitchenCompat.waterskinSips(stack) > 0, "an empty skin: %s", stack);
					skins++;
				} else if (PackWater.bottled(stack)) {
					bottles++;
				} else if (PackWater.medicine(stack)) {
					medicine++;
				}
			}
			check(helper, SurvivalLoot.roll("blocks/stone", random).isEmpty(), "a block dropped it");
			check(helper, SurvivalLoot.roll("chests/spawn_bonus_chest", random).size() == 2, "the bonus chest came short");
		}
		check(helper, skins > 50 && bottles > 50 && medicine > 100 && bare > 800, "skins %s, bottles %s, medicine %s, bare %s", skins, bottles, medicine, bare);
		helper.succeed();
	}
}
