package vn.taczdof;

public final class RevolverTiming {
   private static int ticksOrig(String var0) {
      return switch (var0) {
         case "tacz:rhino357" -> 24;
         case "tacz:taurus500" -> 23;
         case "tacz:taurus943" -> 19;
         case "cib:r8" -> 18;
         case "cib:686" -> 9;
         case "suffuse:m1895" -> 6;
         default -> 16;
      };
   }

   public static int ticks(String var0) {
      if ("daffas_arsenal:taurus".equals(var0) || "daffas_arsenal:taurus2".equals(var0)) {
         return 19;
      } else {
         return "classicr:colt_python".equals(var0) ? 16 : ticksOrig(var0);
      }
   }
}
