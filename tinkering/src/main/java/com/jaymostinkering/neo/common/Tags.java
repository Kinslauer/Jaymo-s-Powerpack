package com.jaymostinkering.neo.common;

import net.minecraft.world.item.DyeColor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/** The common ("c") tags Mantle and Tinkers' Construct use, under the names NeoForge gives them */
public final class Tags {
  private Tags() {}

  public static final class Items {
    private Items() {}

    public static final TagKey<Item> ARMORS = tag("armors");
    public static final TagKey<Item> BONES = tag("bones");
    public static final TagKey<Item> CHESTS_WOODEN = tag("chests/wooden");
    public static final TagKey<Item> COBBLESTONES = tag("cobblestones");
    public static final TagKey<Item> CROPS_CARROT = tag("crops/carrot");
    public static final TagKey<Item> DUSTS_GLOWSTONE = tag("dusts/glowstone");
    public static final TagKey<Item> DUSTS_REDSTONE = tag("dusts/redstone");
    public static final TagKey<Item> DYES = tag("dyes");
    public static final TagKey<Item> ENDER_PEARLS = tag("ender_pearls");
    public static final TagKey<Item> END_STONES = tag("end_stones");
    public static final TagKey<Item> FEATHERS = tag("feathers");
    public static final TagKey<Item> FENCES_WOODEN = tag("fences/wooden");
    public static final TagKey<Item> FENCE_GATES_WOODEN = tag("fence_gates/wooden");
    public static final TagKey<Item> GEMS = tag("gems");
    public static final TagKey<Item> GEMS_AMETHYST = tag("gems/amethyst");
    public static final TagKey<Item> GEMS_DIAMOND = tag("gems/diamond");
    public static final TagKey<Item> GEMS_EMERALD = tag("gems/emerald");
    public static final TagKey<Item> GEMS_LAPIS = tag("gems/lapis");
    public static final TagKey<Item> GEMS_QUARTZ = tag("gems/quartz");
    public static final TagKey<Item> GLASS_BLOCKS = tag("glass_blocks");
    public static final TagKey<Item> GLASS_BLOCKS_CHEAP = tag("glass_blocks/cheap");
    public static final TagKey<Item> GLASS_BLOCKS_COLORLESS = tag("glass_blocks/colorless");
    public static final TagKey<Item> GLASS_BLOCKS_TINTED = tag("glass_blocks/tinted");
    public static final TagKey<Item> GLASS_PANES = tag("glass_panes");
    public static final TagKey<Item> GLASS_PANES_COLORLESS = tag("glass_panes/colorless");
    public static final TagKey<Item> GRAVELS = tag("gravels");
    public static final TagKey<Item> GUNPOWDERS = tag("gunpowders");
    public static final TagKey<Item> INGOTS = tag("ingots");
    public static final TagKey<Item> INGOTS_COPPER = tag("ingots/copper");
    public static final TagKey<Item> INGOTS_GOLD = tag("ingots/gold");
    public static final TagKey<Item> INGOTS_IRON = tag("ingots/iron");
    public static final TagKey<Item> INGOTS_NETHERITE = tag("ingots/netherite");
    public static final TagKey<Item> LEATHERS = tag("leathers");
    public static final TagKey<Item> MUSHROOMS = tag("mushrooms");
    public static final TagKey<Item> MUSIC_DISCS = tag("music_discs");
    public static final TagKey<Item> NUGGETS = tag("nuggets");
    public static final TagKey<Item> NUGGETS_GOLD = tag("nuggets/gold");
    public static final TagKey<Item> NUGGETS_IRON = tag("nuggets/iron");
    public static final TagKey<Item> OBSIDIANS = tag("obsidians");
    public static final TagKey<Item> ORES = tag("ores");
    public static final TagKey<Item> ORES_DIAMOND = tag("ores/diamond");
    public static final TagKey<Item> ORES_EMERALD = tag("ores/emerald");
    public static final TagKey<Item> ORES_IN_GROUND_NETHERRACK = tag("ores_in_ground/netherrack");
    public static final TagKey<Item> ORES_NETHERITE_SCRAP = tag("ores/netherite_scrap");
    public static final TagKey<Item> ORE_RATES_DENSE = tag("ore_rates/dense");
    public static final TagKey<Item> ORE_RATES_SINGULAR = tag("ore_rates/singular");
    public static final TagKey<Item> ORE_RATES_SPARSE = tag("ore_rates/sparse");
    public static final TagKey<Item> POTIONS = tag("potions");
    public static final TagKey<Item> RAW_MATERIALS = tag("raw_materials");
    public static final TagKey<Item> RODS = tag("rods");
    public static final TagKey<Item> RODS_BLAZE = tag("rods/blaze");
    public static final TagKey<Item> RODS_WOODEN = tag("rods/wooden");
    public static final TagKey<Item> SANDSTONE_BLOCKS = tag("sandstone/blocks");
    public static final TagKey<Item> SANDS_COLORLESS = tag("sands/colorless");
    public static final TagKey<Item> SANDS_RED = tag("sands/red");
    public static final TagKey<Item> SEEDS = tag("seeds");
    public static final TagKey<Item> SLIME_BALLS = tag("slime_balls");
    public static final TagKey<Item> STONES = tag("stones");
    public static final TagKey<Item> STORAGE_BLOCKS = tag("storage_blocks");
    public static final TagKey<Item> STORAGE_BLOCKS_COAL = tag("storage_blocks/coal");
    public static final TagKey<Item> STORAGE_BLOCKS_COPPER = tag("storage_blocks/copper");
    public static final TagKey<Item> STORAGE_BLOCKS_IRON = tag("storage_blocks/iron");
    public static final TagKey<Item> STORAGE_BLOCKS_LAPIS = tag("storage_blocks/lapis");
    public static final TagKey<Item> STORAGE_BLOCKS_REDSTONE = tag("storage_blocks/redstone");
    public static final TagKey<Item> STRINGS = tag("strings");
    public static final TagKey<Item> TOOLS_BOW = tag("tools/bow");
    public static final TagKey<Item> TOOLS_CROSSBOW = tag("tools/crossbow");
    public static final TagKey<Item> TOOLS_FISHING_ROD = tag("tools/fishing_rod");
    public static final TagKey<Item> TOOLS_SHEAR = tag("tools/shear");
    public static final TagKey<Item> TOOLS_SHIELD = tag("tools/shield");
    public static final TagKey<Item> TOOLS_SPEAR = tag("tools/spear");

    private static TagKey<Item> tag(String name) {
      return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", name));
    }
  }

  public static final class Blocks {
    private Blocks() {}

    public static final TagKey<Block> FENCES = tag("fences");
    public static final TagKey<Block> FENCES_WOODEN = tag("fences/wooden");
    public static final TagKey<Block> FENCE_GATES_WOODEN = tag("fence_gates/wooden");
    public static final TagKey<Block> GLASS_BLOCKS = tag("glass_blocks");
    public static final TagKey<Block> GLASS_BLOCKS_CHEAP = tag("glass_blocks/cheap");
    public static final TagKey<Block> GLASS_BLOCKS_COLORLESS = tag("glass_blocks/colorless");
    public static final TagKey<Block> GLASS_BLOCKS_TINTED = tag("glass_blocks/tinted");
    public static final TagKey<Block> GLASS_PANES = tag("glass_panes");
    public static final TagKey<Block> GLASS_PANES_COLORLESS = tag("glass_panes/colorless");
    public static final TagKey<Block> ORES = tag("ores");
    public static final TagKey<Block> ORES_GOLD = tag("ores/gold");
    public static final TagKey<Block> ORES_IN_GROUND_NETHERRACK = tag("ores_in_ground/netherrack");
    public static final TagKey<Block> ORE_RATES_SINGULAR = tag("ore_rates/singular");
    public static final TagKey<Block> STORAGE_BLOCKS = tag("storage_blocks");
    public static final TagKey<Block> STORAGE_BLOCKS_NETHERITE = tag("storage_blocks/netherite");

    /** Blocks Tinkers' marks as wood tier; nothing reads it, as on NeoForge */
    public static final TagKey<Block> NEEDS_WOOD_TOOL = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("neoforge", "needs_wood_tool"));
    /** Blocks Tinkers' marks as gold tier; nothing reads it, as on NeoForge */
    public static final TagKey<Block> NEEDS_GOLD_TOOL = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("neoforge", "needs_gold_tool"));
    /** Blocks that need a netherite tier tool; the block tags put it in every lower tier's "incorrect for" tag */
    public static final TagKey<Block> NEEDS_NETHERITE_TOOL = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("neoforge", "needs_netherite_tool"));

    private static TagKey<Block> tag(String name) {
      return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", name));
    }
  }

  public static final class Fluids {
    private Fluids() {}

    public static final TagKey<Fluid> BEETROOT_SOUP = tag("beetroot_soup");
    public static final TagKey<Fluid> GASEOUS = tag("gaseous");
    public static final TagKey<Fluid> HIDDEN_FROM_RECIPE_VIEWERS = tag("hidden_from_recipe_viewers");
    public static final TagKey<Fluid> HONEY = tag("honey");
    public static final TagKey<Fluid> LAVA = tag("lava");
    public static final TagKey<Fluid> MILK = tag("milk");
    public static final TagKey<Fluid> MUSHROOM_STEW = tag("mushroom_stew");
    public static final TagKey<Fluid> POTION = tag("potion");
    public static final TagKey<Fluid> RABBIT_STEW = tag("rabbit_stew");
    public static final TagKey<Fluid> WATER = tag("water");

    private static TagKey<Fluid> tag(String name) {
      return TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath("c", name));
    }
  }

  /** The common tag for a colour's dyes ({@code c:dyes/<colour>}), as NeoForge's DyeColor#getTag */
  public static TagKey<Item> dyeTag(DyeColor color) {
    return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "dyes/" + color.getName()));
  }

  /** The common tag for things dyed a colour ({@code c:dyed/<colour>}), as NeoForge's DyeColor#getDyedTag */
  public static TagKey<Item> dyedTag(DyeColor color) {
    return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "dyed/" + color.getName()));
  }
}
