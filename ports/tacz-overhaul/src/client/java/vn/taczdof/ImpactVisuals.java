package vn.taczdof;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class ImpactVisuals {
   private static final Set<String> seen = new HashSet<>();
   private static boolean atlasWarned;

   private static float knownSize(String var0) {
      if (var0 == null) {
         return 0.0F;
      }

      String var1 = var0.toLowerCase(Locale.ROOT);
      int var2 = var1.lastIndexOf(58);
      if (var2 >= 0) {
         var1 = var1.substring(var2 + 1);
      }

      var1 = var1.replace("_", "").replace("-", "").replace(".", "");
      var1 = var1.replaceFirst("^(ammo|bullet|round)", "").replaceFirst("(ammo|bullet|round)$", "");
      if (var1.contains("22wmr") || var1.contains("46x30") || var1.contains("57x28")) {
         return 0.035F;
      } else if (var1.contains("545x39") || var1.contains("556x45") || var1.contains("58x42")) {
         return 0.06F;
      } else if (var1.contains("50bmg") || var1.contains("127x99") || var1.contains("127x108") || var1.contains("12ga") || var1.startsWith("12g")) {
         return 0.155F;
      } else if (var1.contains("45acp") || var1.contains("4570") || var1.contains("50ae") || var1.contains("500mag")) {
         return 0.12F;
      } else if (var1.contains("762")
         || var1.contains("6x43")
         || var1.contains("68x51")
         || var1.contains("300blk")
         || var1.contains("792x57")
         || var1.contains("308")
         || var1.contains("3006")) {
         return 0.075F;
      } else {
         return !var1.contains("9mm")
               && !var1.contains("9x19")
               && !var1.contains("9x18")
               && !var1.contains("9x39")
               && !var1.contains("357mag")
               && !var1.contains("338")
            ? 0.0F
            : 0.09F;
      }
   }

   public static float size(String var0) {
      return VisualRev36.decal(var0, null);
   }

   public static float size(String var0, String var1) {
      return PelletDecals.apply(VisualRev36.decal(var0, var1), var0, var1);
   }

   public static int variant(double var0, double var2, double var4, String var6) {
      long var7 = Double.doubleToLongBits(var0) * 31L
         + Double.doubleToLongBits(var2) * 17L
         + Double.doubleToLongBits(var4) * 13L
         + (var6 == null ? 0 : var6.hashCode());
      return (int)((var7 ^ var7 >>> 32) & 3L);
   }

   public static synchronized void trace(String var0, float var1) {
      if (seen.size() < 24 && seen.add(String.valueOf(var0))) {
         System.out.println("[TaCZ Overhaul] Decal ammo=" + var0 + " size=" + var1);
      }
   }

   public static synchronized void atlasWarning(String var0) {
      if (!atlasWarned) {
         atlasWarned = true;
         System.err.println("[TaCZ Overhaul] Impact atlas unavailable; decal size still applied: " + var0);
      }
   }
}
