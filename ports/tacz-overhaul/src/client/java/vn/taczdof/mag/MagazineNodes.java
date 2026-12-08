package vn.taczdof.mag;

import com.tacz.guns.client.model.bedrock.BedrockModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MagazineNodes {
   private static final Set<String> BLOCKED = Set.of(
      "release",
      "catch",
      "well",
      "button",
      "latch",
      "view",
      "refit",
      "hand",
      "lefthand",
      "righthand",
      "lh",
      "rh",
      "additional",
      "spare",
      "dummy",
      "chamber",
      "barrel",
      "bolt",
      "trigger",
      "receiver"
   );

   private static String normalized(String var0) {
      return var0 == null ? "" : var0.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   private static boolean token(String var0, Set<String> var1) {
      for (String var5 : var0.split("_")) {
         if (var1.contains(var5)) {
            return true;
         }
      }

      return false;
   }

   static boolean excluded(String var0) {
      String var1 = normalized(var0);
      return token(var1, BLOCKED)
         || var1.contains("magwell")
         || var1.contains("magrelease")
         || var1.contains("magazinecatch")
         || var1.contains("magcatch")
         || var1.contains("magazine_release");
   }

   static boolean rounds(String var0) {
      if (LoadedMagazineRev20.roundName(var0)) {
         return true;
      }

      String var1 = normalized(var0);
      return var1.startsWith("bullet")
         || var1.startsWith("round")
         || var1.startsWith("cartridge")
         || var1.startsWith("shell")
         || var1.equals("ammo")
         || var1.startsWith("ammo_");
   }

   static int variant(String var0) {
      String var1 = normalized(var0);
      if (var1.matches(".*(?:^|_)mag_(?:standard|default)(?:_|$).*")) {
         return 0;
      }

      Matcher var2 = Pattern.compile("(?:^|_)(?:mag|magazine)_(?:extended|extend|ext)_?([1-9][0-9]*)(?:_|$)").matcher(var1);
      if (var2.find()) {
         try {
            return Integer.parseInt(var2.group(1));
         } catch (NumberFormatException var4) {
         }
      }

      return -1;
   }

   static List<Object> list(BedrockPart var0, String var1) throws ReflectiveOperationException {
      return (List<Object>)BedrockPart.class.getField(var1).get(var0);
   }

   private static boolean childExcluded(String var0) {
      String var1 = normalized(var0);
      return token(
         var1,
         Set.of(
            "hand", "lefthand", "righthand", "lh", "rh", "additional", "spare", "refit", "view", "dummy", "chamber", "barrel", "bolt", "trigger", "receiver"
         )
      );
   }

   private static int geometry(BedrockPart var0, int var1, int var2) throws ReflectiveOperationException {
      if (var2 <= 64 && (var2 == 0 ? !excluded(var0.name) : !childExcluded(var0.name)) && !rounds(var0.name)) {
         int var3 = variant(var0.name);
         if (var3 >= 0 && var3 != var1) {
            return 0;
         }

         int var4 = list(var0, "cubes").size();

         for (Object var6 : list(var0, "children")) {
            var4 += geometry((BedrockPart)var6, var1, var2 + 1);
         }

         return var4;
      } else {
         return 0;
      }
   }

   private static int score(String var0, int var1) {
      String var2 = normalized(var0);
      if (!excluded(var2) && !rounds(var2)) {
         int var3 = variant(var2);
         if (var3 >= 0) {
            return var3 == var1 ? 1000 : -1;
         } else if (var1 > 0) {
            return -1;
         } else if (var2.equals("magazine") || var2.equals("magzine")) {
            return 850;
         } else if (var2.equals("magazine_body") || var2.equals("gun_mag")) {
            return 800;
         } else if (var2.equals("mag")) {
            return 750;
         } else if (var2.matches("(?:.*_)?(?:magazine|magzine|mag)(?:_?[0-9]+|_body|_short)?")) {
            return 650;
         } else if (var2.contains("magazine") || var2.contains("magzine")) {
            return 450;
         } else {
            return !var2.equals("mag_and_bullet") && !var2.equals("mag_bullet") ? -1 : 400;
         }
      } else {
         return -1;
      }
   }

   public static BedrockPart select(BedrockModel var0, int var1) throws ReflectiveOperationException {
      if (var0 == null) {
         return null;
      }

      if (var1 == -1) {
         for (String var21 : new String[]{"clip", "stripper_clip", "stripperclip", "loading_clip", "ammo_clip", "charger_clip"}) {
            BedrockPart var22 = var0.getNode(var21);
            if (var22 != null && geometry(var22, var1, 0) > 0) {
               return var22;
            }
         }

         return null;
      } else {
         String var2 = var1 == 0 ? "mag_standard" : "mag_extended_" + var1;
         BedrockPart var3 = var0.getNode(var2);
         if (var3 != null && geometry(var3, var1, 0) > 0) {
            return var3;
         } else if (!(BedrockModel.class.getMethod("getIndexBones").invoke(var0) instanceof Map var5)) {
            return null;
         } else {
            ArrayList var6 = new ArrayList();

            for (Object var8 : var5.keySet()) {
               if (var8 instanceof String var9) {
                  var6.add(var9);
               }
            }

            Collections.sort(var6);
            BedrockPart var23 = null;
            int var24 = -1;

            for (Object var10o : var6) {
               String var10 = (String)var10o;
               int var11 = score(var10, var1);
               if (var11 >= 0) {
                  BedrockPart var12 = var0.getNode(var10);
                  if (var12 != null && geometry(var12, var1, 0) != 0) {
                     boolean var13 = false;
                     BedrockPart var14 = var12.getParent();

                     for (int var15 = 0; var14 != null && var15 < 64; var14 = var14.getParent()) {
                        String var16 = normalized(var14.name);
                        int var17 = variant(var16);
                        if (var16.contains("additional") || var16.contains("spare") || var16.contains("refit") || var17 >= 0 && var17 != var1) {
                           var13 = true;
                           break;
                        }

                        var15++;
                     }

                     if (!var13 && var11 > var24) {
                        var24 = var11;
                        var23 = var12;
                     }
                  }
               }
            }

            return var23;
         }
      }
   }

   static BedrockPart detached(BedrockPart var0, int var1, boolean var2, int var3) throws ReflectiveOperationException {
      if (var3 > 64) {
         throw new IllegalArgumentException("magazine hierarchy");
      }

      BedrockPart var4 = new BedrockPart(var0.name);
      var4.x = var2 ? 0.0F : var0.x;
      var4.y = var2 ? 0.0F : var0.y;
      var4.z = var2 ? 0.0F : var0.z;
      var4.xRot = var0.getInitRotX();
      var4.yRot = var0.getInitRotY();
      var4.zRot = var0.getInitRotZ();
      var4.visible = true;
      list(var4, "cubes").addAll(list(var0, "cubes"));

      for (Object var6 : list(var0, "children")) {
         BedrockPart var7 = (BedrockPart)var6;
         int var8 = variant(var7.name);
         if (!childExcluded(var7.name) && !rounds(var7.name) && (var8 < 0 || var8 == var1)) {
            var4.addChild(detached(var7, var1, false, var3 + 1));
         }
      }

      return var4;
   }
}
