package com.jaymoskingdoms.storm;

import java.util.List;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;

/**
 * Amber and aeternium, what the Amber Lightning Staff is made of. Stormcaller made that staff only with Better End
 * (BetterX, code MIT); these are Better End's amber gem and aeternium ingot, the two things the staff needs, and nothing
 * else of it. Better End's art is not free to use, so the art here is our own.
 * <ul>
 * <li><b>Amber ore</b> lies in the End's stone ({@code worldgen/placed_feature/amber_ore}), as in Better End. It gives one
 * or two raw amber (more with Fortune; itself with Silk Touch), and four raw amber make an amber gem.</li>
 * <li><b>Aeternium</b>: Better End alloys it from terminite and netherite in its own furnace, neither of which this pack
 * has; here it is a netherite ingot, two amber gems and two popped chorus fruit on a crafting grid.</li>
 * </ul>
 * Registered with or without Spell Engine, so the End's ore is always there to generate.
 */
public final class Amber {
	public static Block ORE;
	public static Item ORE_ITEM, RAW_AMBER, AMBER_GEM, AETERNIUM_INGOT;

	private Amber() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, StormSpells.id("amber_ore"));
		ORE = Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.SAND)
			.strength(3.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.STONE)));
		ORE_ITEM = item("amber_ore", ORE);
		RAW_AMBER = item("raw_amber", new Item.Properties());
		AMBER_GEM = item("amber_gem", new Item.Properties());
		AETERNIUM_INGOT = item("aeternium_ingot", new Item.Properties().rarity(Rarity.UNCOMMON).fireResistant());
		BiomeModifications.addFeature(BiomeSelectors.foundInTheEnd(), GenerationStep.Decoration.UNDERGROUND_ORES, placed());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(entries -> {
			for (Item item : List.of(RAW_AMBER, AMBER_GEM, AETERNIUM_INGOT)) {
				entries.accept(item);
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(entries -> entries.accept(ORE_ITEM));
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, StormSpells.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static Item item(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, StormSpells.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	/** The ore's placed feature (data). */
	private static ResourceKey<PlacedFeature> placed() {
		return ResourceKey.create(Registries.PLACED_FEATURE, StormSpells.id("amber_ore"));
	}
}
