package com.jaymospowers.tinkering.smithing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.Tin;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.smeltery.Molten;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Epic Knights' grid-made metal gear. Its smithing upgrades, cloth and decorations keep their own recipes. */
public final class EpicKnightsForging {
	private static final String MOD = "magistuarmory";

	private EpicKnightsForging() {
	}

	static void register() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded(MOD)) {
			return;
		}
		// Above both mods' data regardless of mod load order. Keep the pack's crucible route to steel.
		ResourceLoader.registerBuiltinPack(JaymosPowers.id("epic_knights"),
			loader.getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			Component.literal("Jaymo's Powers: Epic Knights smithing"), PackActivationType.ALWAYS_ENABLED);
		Forging.PROVIDERS.add(EpicKnightsForging::options);
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			output.getDisplayStacks().removeIf(EpicKnightsForging::duplicate);
			output.getSearchTabStacks().removeIf(EpicKnightsForging::duplicate);
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops.replaceAll(EpicKnightsForging::canonical));
		// Catch imported stacks without polling inventories or nearby containers every tick.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity drop) {
				ItemStack stack = drop.getItem();
				ItemStack metal = canonical(stack);
				if (metal != stack) {
					drop.setItem(metal);
				}
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			var inventory = handler.player.getInventory();
			for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
				ItemStack stack = inventory.getItem(slot);
				ItemStack metal = canonical(stack);
				if (metal != stack) {
					inventory.setItem(slot, metal);
				}
			}
		});
	}

	private static ItemStack canonical(ItemStack stack) {
		Item metal = replacement(stack);
		return metal == null ? stack : stack.transmuteCopy(metal);
	}

	public static boolean duplicate(ItemStack stack) {
		return replacement(stack) != null;
	}

	// Ordinary steel only. Folded steel keeps its iron-sand provenance.
	private static @Nullable Item replacement(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (id == null || !MOD.equals(id.getNamespace())) {
			return null;
		}
		return switch (id.getPath()) {
			case "steel_ingot" -> Tinkering.STEEL_INGOT;
			case "steel_nugget" -> Tinkering.STEEL_NUGGET;
			case "tin_ingot" -> Tin.TIN_INGOT;
			case "tin_nugget" -> Tin.TIN_NUGGET;
			case "bronze_ingot" -> Tin.BRONZE_INGOT;
			case "bronze_nugget" -> Tin.BRONZE_NUGGET;
			case "silver_ingot" -> Tinkering.SILVER_INGOT;
			case "silver_nugget" -> Tinkering.SILVER_NUGGET;
			default -> null;
		};
	}

	private static List<Forging.Option> options() {
		List<Forging.Option> out = new ArrayList<>();
		// Count the metal of the blade or shield face, including any shortsword used as a blank.
		for (Molten metal : List.of(Molten.IRON, Molten.GOLD, Molten.COPPER, Molten.TIN, Molten.BRONZE, Molten.SILVER, Molten.STEEL)) {
			String prefix = metal.id + "_";
			add(out, metal, prefix, 1, "stylet", "pike");
			add(out, metal, prefix, 2, "shortsword", "katzbalger", "ranseur");
			add(out, metal, prefix, 3, "bastardsword", "estoc", "claymore", "guisarme", "chivalrylance", "heavymace",
				"lochaberaxe", "lucernhammer", "morgenstern", "chainmorgenstern");
			add(out, metal, prefix, 4, "ahlspiess", "concavehalberd", "heavywarhammer", "buckler", "ellipticalshield",
				"heatershield", "kiteshield", "pavese", "roundshield", "target", "tartsche");
			add(out, metal, prefix, 5, "zweihander");
			add(out, metal, prefix, 8, "rondache");
		}
		add(out, Molten.IRON, "", 3, "messer_sword");
		add(out, Molten.STEEL, "", 2, "barbedclub", "pitchfork");
		add(out, Molten.STEEL, "", 3, "heavy_crossbow");
		add(out, Molten.STEEL, "", 5, "blacksmith_hammer");

		// Use the same per-slot costs as the rest of the anvil's armour.
		add(out, Molten.STEEL, "", ArmourForging.INGOTS[0], "armet", "barbute", "bascinet", "chainmail_helmet",
			"cuirassier_helmet", "face_helmet", "grand_bascinet", "greathelm", "kettlehat", "norman_helmet", "sallet", "shishak", "stechhelm");
		add(out, Molten.STEEL, "", ArmourForging.INGOTS[1], "brigandine_chestplate", "chainmail_chestplate", "crusader_chestplate",
			"cuirassier_chestplate", "gothic_chestplate", "halfarmor_chestplate", "jousting_chestplate", "kastenbrust_chestplate",
			"knight_chestplate", "lamellar_chestplate", "platemail_chestplate", "wingedhussar_chestplate", "xivcenturyknight_chestplate");
		// Cuirassier pantyhose and both pairs of plain leather boots stay at the bench.
		add(out, Molten.STEEL, "", ArmourForging.INGOTS[2], "chainmail_leggings", "crusader_leggings",
			"gothic_leggings", "jousting_leggings", "kastenbrust_leggings", "knight_leggings", "platemail_leggings", "xivcenturyknight_leggings");
		add(out, Molten.STEEL, "", ArmourForging.INGOTS[3], "crusader_boots", "gothic_boots", "jousting_boots",
			"kastenbrust_boots", "knight_boots", "lamellar_boots", "platemail_boots", "xivcenturyknight_boots");
		return out;
	}

	private static void add(List<Forging.Option> out, Molten metal, String prefix, int ingots, String... shapes) {
		// One blueprint across all metals for a weapon or shield. Single-material pieces use their own item name.
		String family = prefix.isEmpty() ? "epic_knights/" : "epic_weapon/";
		for (String shape : shapes) {
			BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(MOD, prefix + shape)).ifPresent(item ->
				out.add(new Forging.Option(family + shape + "/" + metal.id, new ItemStack(item), metal, ingots, Forging.hitsFor(ingots))));
		}
	}
}
