package vn.taczdof;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class VisualRev36 {
   private static final Map<String, String> TYPES = new HashMap<>();
   private static final Map<String, String> AMMO = new HashMap<>();

   static String key(String var0) {
      return var0 == null ? "" : var0.toLowerCase(Locale.ROOT);
   }

   static String norm(String var0) {
      var0 = key(var0);
      int var1 = var0.lastIndexOf(58);
      return var0.substring(var1 + 1).replaceAll("[^a-z0-9]", "");
   }

   static String ammo(String var0, String var1) {
      String var2 = norm(var0);
      return !var2.isEmpty() && !var2.equals("null") ? var2 : norm(AMMO.get(key(var1)));
   }

   public static boolean grenade(String var0, String var1) {
      String var2 = ammo(var0, var1);
      String var3 = norm(var1);
      return var2.matches("(?:40mm|40x46|40x53|35mm|35x32mm|grenade.*)") || var3.matches("(?:m203|m320|m79|mk19|qlu11|ags30|gp25|gp30|mgl)");
   }

   public static float decal(String var0, String var1) {
      String var2 = ammo(var0, var1);
      String var3 = TYPES.getOrDefault(key(var1), "");
      String var4 = norm(var1);
      if (grenade(var0, var1)) {
         return 0.27F;
      } else if (var2.matches("(?:50bmg|127x99|127x108)") && !var3.equals("mg")) {
         return 0.105F;
      } else if (var2.matches("(?:50bmg|127x99|127x108)")) {
         return 0.095F;
      } else if (var3.equals("sniper") && !var4.matches("(?:g3sg1|scarmk20|mk14|qbu191|qbu88|svd)")) {
         return 0.09F;
      } else if (var3.equals("pistol") || var3.equals("smg")) {
         return 0.038F;
      } else if (var2.matches("(?:9mm|9x19|9x18|45acp|32acp|22wmr|46x30|57x28|58x21|762x25|765x20mm|8x22|357mag|500mag|50ae)")) {
         return 0.038F;
      } else if (var2.matches("(?:338|nm338|408ct)")) {
         return 0.09F;
      } else if (var2.matches("(?:308|762x51|762x54r?|792x57|3006|68x51|68tvcm|127x55|4570)")) {
         return 0.078F;
      } else if (var3.equals("dmr")) {
         return 0.078F;
      } else {
         return !var3.equals("shotgun") && !var2.matches("(?:12g|12ga|184|23mm|12ll)") ? 0.06F : 0.155F;
      }
   }

   public static float gui(float var0, int var1, boolean var2) {
      if (var2) {
         return 0.85F;
      } else {
         return var1 >= 20 ? 1.02F : Math.max(0.8F, Math.min(1.02F, var0));
      }
   }

   public static boolean useParent(String var0, String var1, String var2) {
      return norm(var0).equals("308")
         && var1 != null
         && var1.matches("(?i)mag_(?:standard|extended_?[1-9][0-9]*)")
         && var2 != null
         && var2.matches("(?i)mag(?:azine|zine)");
   }

   public static int impactVariant(int var0, String var1, String var2) {
      return grenade(var1, var2) ? 4 + (var0 & 3) : var0;
   }

   public static Object magRoot(Object var0, String var1) {
      if (var0 != null && norm(var1).equals("308")) {
         try {
            Class var2 = var0.getClass();
            Object var3 = var2.getMethod("getParent").invoke(var0);
            if (var3 != null && useParent(var1, String.valueOf(var2.getField("name").get(var0)), String.valueOf(var2.getField("name").get(var3)))) {
               return var3;
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var4) {
         }

         return var0;
      } else {
         return var0;
      }
   }

   public static Object shellResource(Object var0) {
      if (var0 != null && "suffuse:23mm".equals(var0.toString())) {
         try {
            return var0.getClass().getConstructor(String.class).newInstance("tacz:12g");
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var2) {
            return var0;
         }
      } else {
         return var0;
      }
   }

   public static boolean casingChamber(boolean var0, String var1) {
      return var0 || "suffuse:ks23m".equals(var1);
   }

   public static String shellAmmo(String var0) {
      return "suffuse:23mm".equals(var0) ? "tacz:12g" : var0;
   }

   static {
      try (InputStream var0 = VisualRev36.class.getResourceAsStream("/rev36_visual_profiles.tsv")) {
         if (var0 != null) {
            String var2;
            try (BufferedReader var1 = new BufferedReader(new InputStreamReader(var0, StandardCharsets.UTF_8))) {
               while ((var2 = var1.readLine()) != null) {
                  String[] var3 = var2.split("\t", -1);
                  if (var3.length == 3) {
                     TYPES.put(var3[0], var3[1]);
                     AMMO.put(var3[0], var3[2]);
                  }
               }
            }
         }
      } catch (IOException var8) {
      }
   }
}
