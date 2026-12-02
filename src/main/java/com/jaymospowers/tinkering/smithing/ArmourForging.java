package com.jaymospowers.tinkering.smithing;

import com.jaymospowers.tinkering.smeltery.Molten;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * (Smithing) Armour is hammered out on the Smithing Anvil: iron, gold and copper helmets, chestplates, leggings and
 * boots, for the ingots the grid recipe took (5, 8, 7, 4; the grid recipes are switched off in data,
 * tools/tinkering_assets.py), with blows to match ({@link Forging#hitsFor}). The piece takes its grade like any head
 * ({@link Grades#bake} adds or takes away armour points and durability).
 */
public final class ArmourForging {
	/** Ingots each piece takes: helmet, chestplate, leggings, boots (vanilla's). */
	public static final int[] INGOTS = {5, 8, 7, 4};
	private static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
	/** Kingdoms' crested bronze is light kit: as little bronze as Frontier's settler gear takes iron. */
	private static final int[] LIGHT = {3, 5, 4, 2};

	private ArmourForging() {
	}

	static void register() {
		Forging.PROVIDERS.add(ArmourForging::options);
	}

	private static List<Forging.Option> options() {
		List<Forging.Option> out = new ArrayList<>();
		add(out, Molten.IRON, new Item[] {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS});
		add(out, Molten.GOLD, new Item[] {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS});
		add(out, Molten.COPPER, new Item[] {Items.COPPER_HELMET, Items.COPPER_CHESTPLATE, Items.COPPER_LEGGINGS, Items.COPPER_BOOTS});
		// (0.18.102) bog iron, only once Kingdoms' bog iron has been mined and melted
		if (com.jaymospowers.tinkering.Tinkering.BOG_IRON_ARMOUR[0] != null) {
			add(out, Molten.BOG_IRON, com.jaymospowers.tinkering.Tinkering.BOG_IRON_ARMOUR);
		}
		if (com.jaymospowers.tinkering.StarMetals.NULL_IRON_ARMOUR[0] != null) {
			add(out, Molten.NULL_IRON, com.jaymospowers.tinkering.StarMetals.NULL_IRON_ARMOUR);
		}
		// Kingdoms' bronze panoplies, found by id (without Kingdoms there are none); the set is the id's middle part
		kingdomsSet(out, "crested_bronze", LIGHT);
		kingdomsSet(out, "heavy_bronze", INGOTS);
		return out;
	}

	private static void add(List<Forging.Option> out, Molten metal, Item[] items) {
		for (int i = 0; i < items.length; i++) {
			out.add(new Forging.Option("armour/" + metal.id + "/" + PIECES[i], new ItemStack(items[i]), metal, INGOTS[i], Forging.hitsFor(INGOTS[i])));
		}
	}

	private static void kingdomsSet(List<Forging.Option> out, String set, int[] ingots) {
		for (int i = 0; i < PIECES.length; i++) {
			Item item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", set + "_" + PIECES[i])).orElse(null);
			if (item != null) {
				out.add(new Forging.Option("armour/" + set + "/" + PIECES[i], new ItemStack(item), Molten.BRONZE, ingots[i], Forging.hitsFor(ingots[i])));
			}
		}
	}
}
