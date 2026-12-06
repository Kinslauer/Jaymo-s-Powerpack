package vn.taczdof.mag;

import com.tacz.guns.client.model.bedrock.BedrockPart;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class LoadedMagazineRev20 {
   private static final Pattern ROUND = Pattern.compile(
      "(?:(?:[0-9]+(?:x[0-9]+)?_)?(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)|(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)(?:_[0-9]+(?:x[0-9]+)?)?)(?:_?(?:in_)?(?:mag|magazine|magzine|clip|box|drum|chain|belt|group))?(?:_?\\d+)?"
   );
   private static final Pattern PREFIX = Pattern.compile(
      "(?:mag|magazine|magzine|clip|box|drum|chain|belt|group)_(?:(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet)(?:_[0-9]+(?:x[0-9]+)?)?|(?:[0-9]+(?:x[0-9]+)?_)?(?:bullet|round|cartridge|ammo|shell|projectile|rocket|grenade|slug|pellet))(?:_?\\d+)?"
   );

   private static String norm(String var0) {
      return var0 == null ? "" : var0.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   static int rank(String var0) {
      String var1 = norm(var0);
      if (var1.matches(".*(?:chamber|barrel|casing|eject|spent|shell_casing|holder|cover|guide|release|test|spare|additional|refit|hand).*")) {
         return -1;
      } else if (ROUND.matcher(var1).matches()) {
         return var1.matches(".*(?:mag|clip|box|drum|chain|belt|group).*") ? 100 : 60;
      } else {
         return -1;
      }
   }

   static boolean roundName(String var0) {
      return rank(var0) >= 0;
   }

   private static boolean container(String var0) {
      var0 = norm(var0);
      return !MagazineNodes.excluded(var0)
         && var0.matches(".*(?:magazine|magzine|(?:^|_)mag(?:_|$)|(?:^|_)clip(?:_|$)|(?:^|_)drum(?:_|$)|(?:^|_)box(?:_|$)).*");
   }

   private static boolean allowed(BedrockPart var0, int var1) {
      String var2 = norm(var0.name);
      int var3 = MagazineNodes.variant(var2);
      return !MagazineNodes.excluded(var2) && !var2.matches(".*(?:additional|spare|refit|dummy|magwell|magrelease|magcatch).*") && (var3 < 0 || var3 == var1);
   }

   private static List<Object> list(BedrockPart var0, String var1) throws ReflectiveOperationException {
      return MagazineNodes.list(var0, var1);
   }

   private static int count(BedrockPart var0, int var1) throws ReflectiveOperationException {
      if (var1 > 32) {
         return 0;
      }

      int var2 = list(var0, "cubes").size();

      for (Object var4 : list(var0, "children")) {
         var2 += count((BedrockPart)var4, var1 + 1);
         if (var2 > 4096) {
            throw new IllegalArgumentException("mesh size");
         }
      }

      return var2;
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

   private static BedrockPart copy(BedrockPart var0, boolean var1, int var2) throws ReflectiveOperationException {
      if (var2 > 32) {
         throw new IllegalArgumentException("mesh depth");
      }

      BedrockPart var3 = shell(var0, var1);
      list(var3, "cubes").addAll(list(var0, "cubes"));

      for (Object var5 : list(var0, "children")) {
         var3.addChild(copy((BedrockPart)var5, false, var2 + 1));
      }

      return var3;
   }

   private static boolean ancestor(BedrockPart var0, BedrockPart var1) {
      int var2 = 0;

      while (var1 != null && var2 < 64) {
         if (var1 == var0) {
            return true;
         }

         var2++;
         var1 = var1.getParent();
      }

      return false;
   }

   private static BedrockPart path(BedrockPart var0, BedrockPart var1, int var2, boolean var3, boolean var4, int var5) throws ReflectiveOperationException {
      if (var5 > 32) {
         throw new IllegalArgumentException("mesh path");
      }

      if (var0 == var1) {
         return var3 ? MagazineNodes.detached(var0, var2, var4, 0) : copy(var0, var4, 0);
      }

      BedrockPart var6 = shell(var0, var4);

      for (Object var8 : list(var0, "children")) {
         BedrockPart var9 = (BedrockPart)var8;
         if (ancestor(var9, var1)) {
            var6.addChild(path(var9, var1, var2, var3, false, var5 + 1));
            return var6;
         }
      }

      throw new IllegalArgumentException("missing mesh path");
   }

   private static void find(BedrockPart var0, BedrockPart var1, int var2, boolean var3, ArrayList<BedrockPart> var4, int var5) throws ReflectiveOperationException {
      if (var5 <= 24 && allowed(var1, var2)) {
         int var6 = rank(var1.name);
         if (var1 != var0 && var6 >= 0 && (var3 || var6 >= 100) && count(var1, 0) > 0) {
            var4.add(var1);
         } else {
            for (Object var8 : list(var1, "children")) {
               find(var0, (BedrockPart)var8, var2, var3, var4, var5 + 1);
            }
         }
      }
   }

   static NativeMagazineVisual.Pair augment(BedrockPart var0, int var1, NativeMagazineVisual.Pair var2) {
      if (var0 != null && var2 != null) {
         try {
            ArrayList<BedrockPart> var3 = new ArrayList<>();
            BedrockPart var4 = var0;
            find(var4, var4, var1, true, var3, 0);
            if (var3.isEmpty() && var2.loaded() != null) {
               return var2;
            }

            if (var3.stream().anyMatch(var0x -> rank(var0x.name) >= 100)) {
               var3.removeIf(var0x -> rank(var0x.name) < 100);
            }

            for (int var5 = 0; var3.isEmpty() && var5 < 3; var5++) {
               BedrockPart var6 = var4.getParent();
               if (var6 == null || !container(var6.name)) {
                  break;
               }

               var4 = var6;
               find(var4, var4, var1, false, var3, 0);
            }

            if (var3.isEmpty()) {
               return var2;
            }

            BedrockPart var10 = path(var4, var0, var1, true, true, 0);
            BedrockPart var11 = new BedrockPart("overhaul_loaded_rev20");
            var11.addChild(path(var4, var0, var1, true, true, 0));

            for (BedrockPart var8 : var3) {
               var11.addChild(path(var4, var8, var1, false, true, 0));
            }

            return new NativeMagazineVisual.Pair(var10, var11);
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var9) {
            return var2;
         }
      } else {
         return var2;
      }
   }
}
