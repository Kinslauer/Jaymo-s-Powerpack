package vn.taczdof.mag;

import com.tacz.guns.client.model.bedrock.BedrockPart;
import java.util.Locale;
import java.util.Set;

final class NativeMagazineVisual {
   private static String norm(String var0) {
      return var0 == null ? "" : var0.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   private static boolean magContainer(String var0) {
      String var1 = norm(var0);
      return !MagazineNodes.excluded(var0) && (var1.contains("magazine") || var1.contains("magzine") || var1.matches("(?:.*_)?mag(?:_.*)?"));
   }

   private static int roundRank(String var0) {
      String var1 = norm(var0);
      if (var1.matches(
         "(?:(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)|(?:[0-9]+(?:x[0-9]+)?_)?(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)|(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)_[0-9]+(?:x[0-9]+)?)_in_(?:mag|magazine|magzine|clip|box|drum|belt|chain|group)(?:_[0-9]+)?"
      )) {
         return 100;
      } else {
         return var1.matches(
               "(?:(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)|(?:[0-9]+(?:x[0-9]+)?_)?(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)|(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)_[0-9]+(?:x[0-9]+)?)_(?:mag|magazine|magzine|clip|box|drum|belt|chain|group)(?:_[0-9]+)?"
            )
            ? 80
            : -1;
      }
   }

   private static boolean contentContainer(String var0) {
      String var1 = norm(var0);
      return var1.equals("magazine")
         || var1.equals("magzine")
         || var1.equals("mag")
         || MagazineNodes.variant(var0) >= 0
         || var1.endsWith("_magazine")
         || var1.endsWith("_mag");
   }

   private static int count(BedrockPart var0, int var1) throws ReflectiveOperationException {
      if (var1 > 32) {
         throw new IllegalArgumentException("native magazine depth");
      }

      int var2 = MagazineNodes.list(var0, "cubes").size();

      for (Object var4 : MagazineNodes.list(var0, "children")) {
         var2 += count((BedrockPart)var4, var1 + 1);
         if (var2 > 4096) {
            throw new IllegalArgumentException("native magazine cube limit");
         }
      }

      return var2;
   }

   private static boolean allowed(BedrockPart var0, int var1) {
      String var2 = norm(var0.name);
      int var3 = MagazineNodes.variant(var0.name);
      return !MagazineNodes.excluded(var0.name)
         && !var2.contains("additional")
         && !var2.contains("spare")
         && !var2.contains("refit")
         && (var3 < 0 || var3 == var1);
   }

   private static boolean ancestor(BedrockPart var0, BedrockPart var1) {
      int var2 = 0;

      while (var1 != null && var2 < 64) {
         if (var0 == var1) {
            return true;
         }

         var2++;
         var1 = var1.getParent();
      }

      return false;
   }

   private static NativeMagazineVisual.Candidate find(BedrockPart var0, BedrockPart var1, int var2, boolean var3, int var4) throws ReflectiveOperationException {
      if (var4 <= 24 && allowed(var1, var2)) {
         int var5 = roundRank(var1.name);
         if (var5 < 0
            && var3
            && var1.getParent() == var0
            && contentContainer(var0.name)
            && Set.of("bullet", "round", "cartridge", "ammo").contains(norm(var1.name))) {
            var5 = 40;
         }

         if (var5 >= 0 && count(var1, 0) > 0) {
            return new NativeMagazineVisual.Candidate(var1, var5 - var4);
         }

         NativeMagazineVisual.Candidate var6 = null;

         for (Object var8 : MagazineNodes.list(var1, "children")) {
            NativeMagazineVisual.Candidate var9 = find(var0, (BedrockPart)var8, var2, var3, var4 + 1);
            if (var9 != null && (var6 == null || var9.rank > var6.rank)) {
               var6 = var9;
            }
         }

         return var6;
      } else {
         return null;
      }
   }

   private static BedrockPart shell(BedrockPart var0, boolean var1) {
      BedrockPart var2 = new BedrockPart(var0.name);
      var2.x = var1 ? 0.0F : var0.x;
      var2.y = var1 ? 0.0F : var0.y;
      var2.z = var1 ? 0.0F : var0.z;
      var2.xRot = var0.getInitRotX();
      var2.yRot = var0.getInitRotY();
      var2.zRot = var0.getInitRotZ();
      var2.visible = true;
      return var2;
   }

   private static BedrockPart copyContent(BedrockPart var0, boolean var1, int var2) throws ReflectiveOperationException {
      if (var2 > 32) {
         throw new IllegalArgumentException("native magazine depth");
      }

      BedrockPart var3 = shell(var0, var1);
      MagazineNodes.list(var3, "cubes").addAll(MagazineNodes.list(var0, "cubes"));

      for (Object var5 : MagazineNodes.list(var0, "children")) {
         var3.addChild(copyContent((BedrockPart)var5, false, var2 + 1));
      }

      return var3;
   }

   private static BedrockPart path(BedrockPart var0, BedrockPart var1, int var2, boolean var3, boolean var4, int var5) throws ReflectiveOperationException {
      if (var5 > 32) {
         throw new IllegalArgumentException("native magazine path depth");
      }

      if (var0 == var1) {
         return var3 ? MagazineNodes.detached(var0, var2, var4, 0) : copyContent(var0, var4, 0);
      }

      BedrockPart var6 = shell(var0, var4);

      for (Object var8 : MagazineNodes.list(var0, "children")) {
         BedrockPart var9 = (BedrockPart)var8;
         if (ancestor(var9, var1)) {
            var6.addChild(path(var9, var1, var2, var3, false, var5 + 1));
            return var6;
         }
      }

      throw new IllegalArgumentException("native magazine branch absent");
   }

   static NativeMagazineVisual.Pair cylinderLegacy(BedrockPart var0, int var1, String var2) throws ReflectiveOperationException {
      String var3 = switch (var2) {
         case "tacz:rhino357" -> "round_group";
         case "tacz:taurus500" -> "roundgroup";
         case "cib:r8" -> "bone29";
         case "suffuse:python" -> "3";
         default -> null;
      };
      if (var3 != null && var0.getParent() != null) {
         BedrockPart var10 = var0.getParent();

         for (Object var6 : MagazineNodes.list(var10, "children")) {
            BedrockPart var7 = (BedrockPart)var6;
            if (var3.equals(var7.name) && count(var7, 0) != 0) {
               BedrockPart var8 = path(var10, var0, var1, true, true, 0);
               BedrockPart var9 = shell(var10, true);
               var9.addChild(MagazineNodes.detached(var0, var1, false, 0));
               var9.addChild(copyContent(var7, false, 0));
               return new NativeMagazineVisual.Pair(var8, var9);
            }
         }

         return build(var0, var1);
      } else {
         return build(var0, var1);
      }
   }

   static NativeMagazineVisual.Pair buildLegacyRev20(BedrockPart var0, int var1) throws ReflectiveOperationException {
      BedrockPart var2 = MagazineNodes.detached(var0, var1, true, 0);
      if (var1 < 0) {
         return new NativeMagazineVisual.Pair(var2, null);
      }

      try {
         BedrockPart var3 = var0;
         NativeMagazineVisual.Candidate var4 = find(var3, var3, var1, true, 0);

         for (int var5 = 0; var4 == null && var5 < 3; var5++) {
            BedrockPart var6 = var3.getParent();
            if (var6 == null || !magContainer(var6.name)) {
               break;
            }

            var3 = var6;
            var4 = find(var3, var3, var1, true, 0);
         }

         if (var4 != null && var4.node != var0) {
            BedrockPart var8 = path(var3, var0, var1, true, true, 0);
            BedrockPart var9 = new BedrockPart("overhaul_native_loaded");
            var9.addChild(path(var3, var0, var1, true, true, 0));
            var9.addChild(path(var3, var4.node, var1, false, true, 0));
            return new NativeMagazineVisual.Pair(var8, var9);
         } else {
            return new NativeMagazineVisual.Pair(var2, null);
         }
      } catch (RuntimeException | ReflectiveOperationException | LinkageError var7) {
         return new NativeMagazineVisual.Pair(var2, null);
      }
   }

   static NativeMagazineVisual.Pair build(BedrockPart var0, int var1) throws ReflectiveOperationException {
      return LoadedMagazineRev20.augment(var0, var1, buildLegacyRev20(var0, var1));
   }

   static NativeMagazineVisual.Pair cylinder(BedrockPart var0, int var1, String var2) throws ReflectiveOperationException {
      return !var2.equals("daffas_arsenal:taurus") && !var2.equals("daffas_arsenal:taurus2") ? cylinderLegacy(var0, var1, var2) : cylinderDaffa(var0, var1);
   }

   private static NativeMagazineVisual.Pair cylinderDaffa(BedrockPart var0, int var1) throws ReflectiveOperationException {
      return build(var0, var1);
   }

   private record Candidate(BedrockPart node, int rank) {
   }

   record Pair(BedrockPart empty, BedrockPart loaded) {
   }
}
