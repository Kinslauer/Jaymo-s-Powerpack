package vn.persistentballistics;

import java.util.Locale;

public final class GameVisual154 {
   public static boolean thinWood(String var0) {
      if (var0 == null) {
         return false;
      }

      String var1 = var0.substring(var0.indexOf(58) + 1).toLowerCase(Locale.ROOT);
      return var1.matches(
            "(?:dark_oak|oak|spruce|birch|jungle|acacia|mangrove|cherry|bamboo|crimson|warped)_(?:door|trapdoor|fence|fence_gate|button|pressure_plate|sign|wall_sign|hanging_sign|wall_hanging_sign|slab|stairs)"
         )
         || var1.contains("wooden_door")
         || var1.contains("wooden_trapdoor");
   }

   public static int hp(int var0, String var1, boolean var2) {
      return !var2 && !thinWood(var1) ? var0 : Math.max(1, Math.round(var0 * 0.55F));
   }

   public static String sound(String var0) {
      return switch (var0) {
         case "FRAGILE" -> "glass";
         case "FOLIAGE", "SOFT" -> "soft";
         case "SOIL" -> "soil";
         case "WOOD_THIN", "WOOD_SOLID" -> "wood";
         case "METAL_THIN", "METAL" -> "metal";
         default -> "stone";
      };
   }
}
