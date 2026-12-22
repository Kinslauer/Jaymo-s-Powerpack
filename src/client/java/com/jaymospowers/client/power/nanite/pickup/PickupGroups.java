package com.jaymospowers.client.power.nanite.pickup;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The pickup screen's own groups: valuables, junk and mob drops, by name (any this version lacks are skipped). */
final class PickupGroups {
	private PickupGroups() {
	}

	private static final String[] VALUABLES = {"diamond", "emerald", "netherite_ingot", "netherite_scrap", "ancient_debris", "gold_ingot",
		"iron_ingot", "copper_ingot", "raw_gold", "raw_iron", "raw_copper", "gold_nugget", "iron_nugget", "copper_nugget", "coal", "lapis_lazuli",
		"redstone", "quartz", "amethyst_shard", "echo_shard", "diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
		"gold_ore", "deepslate_gold_ore", "nether_gold_ore", "iron_ore", "deepslate_iron_ore", "copper_ore", "deepslate_copper_ore", "coal_ore",
		"deepslate_coal_ore", "lapis_ore", "deepslate_lapis_ore", "redstone_ore", "deepslate_redstone_ore", "nether_quartz_ore", "diamond_block",
		"emerald_block", "gold_block", "iron_block", "netherite_block", "raw_gold_block", "raw_iron_block", "enchanted_book",
		"enchanted_golden_apple", "golden_apple", "totem_of_undying", "nether_star", "elytra", "heart_of_the_sea", "trident", "mace",
		"heavy_core", "dragon_egg", "dragon_head", "wither_skeleton_skull", "experience_bottle", "name_tag", "saddle", "trial_key",
		"ominous_trial_key", "breeze_rod", "shulker_shell", "disc_fragment_5", "sniffer_egg", "nautilus_shell"};
	private static final String[] JUNK = {"cobblestone", "cobbled_deepslate", "dirt", "coarse_dirt", "rooted_dirt", "gravel", "sand", "red_sand",
		"andesite", "diorite", "granite", "tuff", "calcite", "netherrack", "blackstone", "basalt", "smooth_basalt", "deepslate", "end_stone",
		"soul_sand", "soul_soil", "mud", "dripstone_block", "pointed_dripstone", "dead_bush", "poisonous_potato", "rotten_flesh", "wheat_seeds",
		"beetroot_seeds", "stick", "flint", "kelp", "cobweb"};
	private static final String[] MOB_DROPS = {"rotten_flesh", "bone", "bone_meal", "string", "spider_eye", "gunpowder", "ender_pearl",
		"slime_ball", "magma_cream", "blaze_rod", "breeze_rod", "ghast_tear", "phantom_membrane", "leather", "feather", "rabbit_hide",
		"rabbit_foot", "ink_sac", "glow_ink_sac", "arrow", "tipped_arrow", "prismarine_shard", "prismarine_crystals", "shulker_shell", "egg",
		"blue_egg", "brown_egg", "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon", "tropical_fish", "pufferfish",
		"armadillo_scute", "turtle_scute", "nautilus_shell", "white_wool", "skeleton_skull", "zombie_head", "creeper_head", "piglin_head",
		"wither_skeleton_skull", "trident", "iron_ingot", "poppy", "carrot", "potato", "gold_nugget", "emerald", "wither_rose"};

	static List<Item> valuables() {
		final Set<Item> out = new LinkedHashSet<>(named(VALUABLES));
		for (Item item : BuiltInRegistries.ITEM) {
			final Identifier id = BuiltInRegistries.ITEM.getKey(item);
			final String path = id.getPath();
			if (path.startsWith("music_disc_") || path.endsWith("_smithing_template") || path.startsWith("diamond_") || path.startsWith("netherite_")
				|| id.getNamespace().equals(com.jaymospowers.power.nanite.NaniteBody.MOD_ID) && !path.endsWith("_spawn_egg")) {
				out.add(item);
			}
		}
		return new ArrayList<>(out);
	}

	static List<Item> junk() {
		return named(JUNK);
	}

	static List<Item> mobDrops() {
		return named(MOB_DROPS);
	}

	private static List<Item> named(final String[] names) {
		final Set<Item> out = new LinkedHashSet<>();
		for (String name : names) {
			BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name)).filter(item -> item != Items.AIR).ifPresent(out::add);
		}
		return new ArrayList<>(out);
	}
}
