package vn.taczdof.mag;

public final class TimingHudRev187 {
   private static long cueOrig(String var0) {
      return switch (var0) {
         case "tacz:rhino357" -> 2433L;
         case "tacz:taurus500" -> 2133L;
         case "cib:r8" -> 2750L;
         case "suffuse:python" -> 2833L;
         default -> -1L;
      };
   }

   public static boolean target(String var0) {
      return var0.endsWith(":762x39") || var0.endsWith(":762x39mm");
   }

   public static float gui(float var0, String var1) {
      return target(var1) ? 1.11F : var0;
   }

   public static long cue(String var0) {
      if ("classicr:colt_python".equals(var0)) {
         return 1850L;
      } else {
         return !"daffas_arsenal:taurus".equals(var0) && !"daffas_arsenal:taurus2".equals(var0) ? cueOrig(var0) : 3250L;
      }
   }
}
