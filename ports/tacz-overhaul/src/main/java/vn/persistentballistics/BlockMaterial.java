package vn.persistentballistics;

import java.util.Locale;

public enum BlockMaterial {
   FRAGILE(100, 1.6),
   FOLIAGE(120, 1.55),
   SOFT(220, 1.25),
   SOIL(450, 1.15),
   WOOD_THIN(550, 0.85),
   WOOD_SOLID(780, 0.68),
   SOFT_STONE(850, 0.7),
   MASONRY(1180, 0.54),
   STONE(1320, 0.48),
   DENSE_STONE(1650, 0.38),
   CONCRETE(1720, 0.4),
   METAL_THIN(1100, 0.44),
   METAL(1950, 0.22),
   OBSIDIAN(2000, 0.3),
   DEFAULT(930, 0.72);

   public final int hp;
   public final double transmitted;

   BlockMaterial(int nullxx, double nullxxx) {
      this.hp = nullxx;
      this.transmitted = nullxxx;
   }

   private static boolean any(String var0, String... var1) {
      for (String var5 : var1) {
         if (var0.contains(var5)) {
            return true;
         }
      }

      return false;
   }

   public static BlockMaterial classify(String var0, boolean var1, boolean var2) {
      String var3 = var0 == null ? "" : var0.substring(var0.indexOf(58) + 1).toLowerCase(Locale.ROOT);
      if (any(var3, "reinforced", "bulletproof", "blastproof", "tungsten", "titanium", "hardenedsteel")) {
         return GameCover156.material(METAL, var0);
      } else if (any(var3, "concrete_powder", "powder_concrete")) {
         return GameCover156.material(SOIL, var0);
      } else if (any(var3, "obsidian", "ancientdebris", "ancient_debris")) {
         return GameCover156.material(OBSIDIAN, var0);
      } else if (any(var3, "glass", "glass_pane", "window", "ice", "frosted_ice")) {
         return GameCover156.material(FRAGILE, var0);
      } else if (any(
         var3,
         "leaves",
         "leaf",
         "sapling",
         "flower",
         "grass_plant",
         "tall_grass",
         "fern",
         "vine",
         "mushroom",
         "crop",
         "wheat",
         "carrots",
         "potatoes",
         "bamboo",
         "seagrass",
         "kelp",
         "cactus",
         "sugar_cane"
      )) {
         return GameCover156.material(FOLIAGE, var0);
      } else if (any(var3, "carpet", "wool", "hay_block", "sponge", "scaffolding", "snow", "web", "cloth", "fabric", "paper", "slime_block", "honey_block")) {
         return GameCover156.material(SOFT, var0);
      } else if (any(var3, "iron_bars", "iron_door", "iron_trapdoor", "chain", "thin_metal", "metal_sheet", "sheetmetal", "metal_plate")) {
         return GameCover156.material(METAL_THIN, var0);
      } else if (any(var3, "gold_block", "goldblock")) {
         return GameCover156.material(METAL_THIN, var0);
      } else if (any(var3, "ore", "cobble")) {
         return GameCover156.material(STONE, var0);
      } else if (any(var3, "steel", "iron", "netherite", "copper", "metal", "anvil", "lead_block", "bronze", "aluminum", "aluminium")) {
         return GameCover156.material(METAL, var0);
      } else if (var1
         || any(var3, "planks", "plank", "wooden_door", "wooden_trapdoor", "fence", "fence_gate", "wooden_button", "wooden_pressure", "sign", "bookshelf")) {
         return GameCover156.material(WOOD_THIN, var0);
      } else if (any(var3, "_stairs", "_slab", "_button", "_pressure_plate")
         && any(var3, "oak_", "spruce_", "birch_", "jungle_", "acacia_", "mangrove_", "cherry_", "bamboo_", "crimson_", "warped_")) {
         return GameCover156.material(WOOD_THIN, var0);
      } else if (var2 || any(var3, "log", "wood", "stem", "hyphae", "stripped_", "bark")) {
         return GameCover156.material(WOOD_SOLID, var0);
      } else if (any(var3, "concrete", "cement", "reinforced_stone", "reinforced_brick")) {
         return GameCover156.material(CONCRETE, var0);
      } else if (any(var3, "deepslate", "basalt", "blackstone", "end_stone", "prismarine", "purpur", "amethyst_block")) {
         return GameCover156.material(DENSE_STONE, var0);
      } else if (any(var3, "sandstone", "netherrack", "soul_sand", "soul_soil", "tuff", "calcite", "dripstone")) {
         return GameCover156.material(SOFT_STONE, var0);
      } else if (any(var3, "brick", "terracotta", "mud_brick", "nether_brick", "quartz", "stone_brick")) {
         return GameCover156.material(MASONRY, var0);
      } else if (any(var3, "stone", "granite", "andesite", "diorite", "slate", "cobblestone")) {
         return GameCover156.material(STONE, var0);
      } else {
         return any(var3, "dirt", "sand", "gravel", "clay", "mud", "farmland", "grass_block", "mycelium", "podzol", "rooted_dirt", "path", "soil")
            ? GameCover156.material(SOIL, var0)
            : GameCover156.material(DEFAULT, var0);
      }
   }

   public static int hp(BlockMaterial var0, float var1) {
      if (var0 != DEFAULT) {
         return var0.hp;
      } else {
         return !Float.isFinite(var1) ? 930 : (int)Math.max(100L, Math.min(2000L, Math.round(110.0 + 1890.0 * (1.0 - Math.exp(-Math.max(0.0F, var1) / 4.0)))));
      }
   }

   public static int hitDamage(float var0, double var1, AmmoClassifier.Group var3, BlockMaterial var4) {
      double var5 = var0 * var1 * AmmoClassifier.multiplier(var3) * var4.transmitted;
      return Double.isFinite(var5) && !(var5 <= 0.0) ? Math.max(1, Math.min(100, (int)Math.round(var5))) : 0;
   }
}
