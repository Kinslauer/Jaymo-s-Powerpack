package vn.persistentballistics;

public final class GameCover156 {
   private static String path(String var0) {
      if (var0 == null) {
         return "";
      }

      int var1 = var0.indexOf(58);
      if (var1 >= 0) {
         var0 = var0.substring(var1 + 1);
      }

      int var2 = var0.indexOf(125);
      if (var2 >= 0) {
         var0 = var0.substring(0, var2);
      }

      var2 = var0.indexOf(91);
      if (var2 >= 0) {
         var0 = var0.substring(0, var2);
      }

      return var0;
   }

   static boolean log(String var0) {
      return var0.endsWith("_log")
         || var0.endsWith("_wood")
         || var0.endsWith("_stem")
         || var0.endsWith("_hyphae")
         || var0.equals("bamboo_block")
         || var0.equals("stripped_bamboo_block");
   }

   static boolean solid(String var0) {
      return var0.equals("iron_block")
         || var0.equals("gold_block")
         || var0.equals("diamond_block")
         || var0.equals("netherite_block")
         || var0.equals("copper_block")
         || var0.matches("(?:waxed_)?(?:exposed_|weathered_|oxidized_)?(?:cut_)?copper(?:_block)?");
   }

   public static int gate(int var0, String var1, int var2) {
      String var3 = path(var1);
      return var2 == 5 || !solid(var3) && !log(var3) ? var0 : Integer.MAX_VALUE;
   }

   public static BlockMaterial material(BlockMaterial var0, String var1) {
      String var2 = path(var1);
      return solid(var2) ? BlockMaterial.METAL : (log(var2) ? BlockMaterial.WOOD_SOLID : var0);
   }
}
