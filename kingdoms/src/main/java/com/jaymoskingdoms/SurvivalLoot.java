package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Water and medicine in the chests of the world (Andy, 2026-12-27: "add water bottles and leather waterskins and other
 * water survival items and medicine to loot pools"). Every table under a {@code chests/} folder, whichever mod's it is, may
 * hold something to drink from and something to mend with, each rolled on its own: likelier where people lived (a village's
 * houses), likelier water in the desert, and both in the bonus chest. Jaymo's Kitchen's and Jaymo's Powers' things, looked
 * up by id: without them there's nothing added but a plain bottle of water.
 */
final class SurvivalLoot {
	/** The chance of water, and of medicine, in any chest; where people lived; and of water in a desert's. */
	static final float WATER = 0.22F, MEDICINE = 0.22F, LIVED_IN = 0.40F, DESERT_WATER = 0.55F;
	/** The words in a table's path that say people lived there, or that it's in the desert. */
	private static final List<String> HOMES = List.of("village", "house", "camp", "outpost", "igloo", "kitchen", "larder", "hut", "shipwreck_supply"),
		DESERTS = List.of("desert", "pyramid", "sunstep", "badlands");

	/** One find: its weight, and what it is. */
	private record Find(int weight, NpcPockets.Thing thing) {
	}

	/** Drinks and what holds them; one of Kitchen's skins comes filled. */
	private static final List<Find> WATERS = List.of(find(40, "jaymoskitchen:clean_water", 1, 3), find(25, "jaymoskitchen:waterskin_leather", 1, 1),
		find(10, "jaymoskitchen:clay_jug", 1, 1), find(10, "jaymoskitchen:bladder_flask", 1, 1), find(10, "jaymoskitchen:water_filter", 1, 1),
		find(5, "jaymoskitchen:waterskin_iron", 1, 1));
	private static final List<Find> MEDICINES = List.of(find(25, StoryMeds.BANDAGE, 1, 3), find(15, StoryMeds.CLEAN_RAG, 1, 3),
		find(10, StoryMeds.SPLINT, 1, 2), find(10, StoryMeds.YARROW, 1, 2), find(8, StoryMeds.KNITBONE, 1, 2), find(8, StoryMeds.SALVE, 1, 2),
		find(8, StoryMeds.GARLIC, 1, 2), find(6, StoryMeds.WILLOW, 1, 1), find(5, StoryMeds.NEEDLE, 1, 1), find(3, StoryMeds.SALTS, 1, 1),
		find(2, StoryMeds.POPPY, 1, 1));

	private SurvivalLoot() {
	}

	private static Find find(int weight, String id, int least, int most) {
		return new Find(weight, new NpcPockets.Thing(id, least, most));
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key != null) {
				drops.addAll(roll(key.identifier().getPath(), context.getRandom()));
			}
		});
	}

	/** What is added to one opening of the table at {@code path}: nothing for one that isn't a chest's. */
	static List<ItemStack> roll(String path, RandomSource random) {
		List<ItemStack> out = new ArrayList<>();
		if (!path.contains("chests/")) {
			return out;
		}
		boolean bonus = path.endsWith("spawn_bonus_chest");
		boolean home = HOMES.stream().anyMatch(path::contains);
		float water = DESERTS.stream().anyMatch(path::contains) ? DESERT_WATER : home ? LIVED_IN : WATER;
		if (bonus || random.nextFloat() < water) {
			out.add(water(pick(WATERS, random), random));
		}
		if (bonus || random.nextFloat() < (home ? LIVED_IN : MEDICINE)) {
			out.add(PackWater.roll(pick(MEDICINES, random), random));
		}
		out.removeIf(ItemStack::isEmpty);
		return out;
	}

	/** A skin or a jug comes full of clean water; without Kitchen, a plain bottle. */
	private static ItemStack water(NpcPockets.Thing thing, RandomSource random) {
		ItemStack stack = PackWater.roll(thing, random);
		if (stack.isEmpty()) {
			return PackWater.bottle(1);
		}
		return KitchenCompat.waterskin(stack) ? KitchenCompat.filledWaterskin(thing.id().substring(thing.id().indexOf(':') + 1)) : stack;
	}

	private static NpcPockets.Thing pick(List<Find> from, RandomSource random) {
		int at = random.nextInt(from.stream().mapToInt(Find::weight).sum());
		for (Find f : from) {
			at -= f.weight;
			if (at < 0) {
				return f.thing;
			}
		}
		return from.getFirst().thing;
	}
}
