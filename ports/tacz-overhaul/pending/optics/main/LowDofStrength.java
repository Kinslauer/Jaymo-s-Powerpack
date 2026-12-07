package vn.taczdof;

public final class LowDofStrength {
   private static long start;
   private static long last;
   private static long next;
   private static String path = "";

   private LowDofStrength() {
   }

   private static float unit(float var0) {
      return Float.isFinite(var0) ? Math.max(0.0F, Math.min(1.0F, var0)) : 0.0F;
   }

   public static float opacity(float var0, boolean var1, DofSettings var2) {
      if (var2 != null && var2.enabled) {
         float var3 = unit(var0);
         if (var1) {
            return var3 * unit(var2.highOpacity);
         } else if (Float.isFinite(var2.lowBlurPixels) && !(var2.lowBlurPixels <= 0.0F) && !(var3 <= 0.005F)) {
            float var4 = unit((var3 - 0.005F) / 0.495F);
            return (float)Math.sqrt(var4) * unit(var2.lowOpacity);
         } else {
            return 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   public static void report(float var0, boolean var1, DofSettings var2, String var3) {
      if (!var1 && var2 != null && var2.enabled) {
         long var4 = System.nanoTime();
         if (!var3.equals(path) || var4 - last > 500000000L) {
            start = var4;
            next = 0L;
            path = var3;
         }

         last = var4;
         if (var4 >= next && var4 - start >= 650000000L) {
            next = var4 + 3000000000L;
            System.out
               .println(
                  "[TaCZ Overhaul][LOW_DOF_SETTLED] path="
                     + var3
                     + " aim="
                     + var0
                     + " configuredOpacity="
                     + var2.lowOpacity
                     + " effectiveOpacity="
                     + opacity(var0, false, var2)
                     + " pixels="
                     + var2.lowBlurPixels
               );
         }
      }
   }
}
