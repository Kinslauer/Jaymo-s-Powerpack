package vn.taczdof;

public final class DofLogic {
   private DofLogic() {
   }

   public static float clamp(float var0) {
      return Math.min(1.0F, Math.max(0.0F, var0));
   }

   public static boolean highScope(float var0, float var1) {
      return Float.isFinite(var0) && var0 >= var1;
   }

   public static float smoothRange(float var0, float var1, float var2) {
      if (!Float.isFinite(var0) || !Float.isFinite(var1) || !Float.isFinite(var2)) {
         return 0.0F;
      }

      if (var2 <= var1) {
         return var0 >= var2 ? 1.0F : 0.0F;
      }

      float var3 = clamp((var0 - var1) / (var2 - var1));
      return var3 * var3 * (3.0F - 2.0F * var3);
   }

   public static float pipZoom(float var0, DofSettings var1) {
      float var2 = var1.autoPipZoom && Float.isFinite(var0) ? Math.max(1.0F, var0) : Math.max(1.0F, var1.fakePipZoom);
      return Math.max(1.0F, Math.min(var1.lensMaxZoom, var2 * var1.pipZoomMultiplier));
   }

   public static double lensFov(double var0, float var2, float var3, DofSettings var4) {
      if (!Double.isFinite(var0) || var0 <= 1.0 || var0 >= 179.0) {
         var0 = 70.0;
      }

      double var5 = Math.max(1.0F, Double.isFinite(var2) ? var2 : 1.0F);
      double var7 = 1.0 + (var5 - 1.0) * clamp(var3);
      double var9 = Math.toRadians(var0);
      return Math.toDegrees(2.0 * Math.atan(Math.tan(var9 / 2.0) / var7));
   }

   public static float opacity(float var0, float var1, DofSettings var2) {
      return clamp(var0) * (highScope(var1, var2.zoomThreshold) ? var2.highOpacity : var2.lowOpacity);
   }
}
