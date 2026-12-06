package vn.taczdof;

public final class OpticsRev49 {
   private static float x;
   private static float y;
   private static boolean valid;

   public static void reset() {
      valid = false;
      y = 0.0F;
      x = 0.0F;
   }

   public static void center(float var0, float var1, double var2) {
      PipLifecycleRev152.center(var0, var1);
      if (Float.isFinite(var0) && Float.isFinite(var1) && var0 >= 0.0F && var0 <= 1.0F && var1 >= 0.0F && var1 <= 1.0F) {
         x = var0 - 0.5F;
         y = var1 - 0.5F;
         valid = true;
      }
   }

   public static float[] offset(int var0, int var1, float var2) {
      if (valid) {
         return PipLifecycleRev152.frameCenter(new float[]{x, y});
      }

      float[] var3 = FreeAimShotRev18.lensOffset(var0, var1, 2.0F);
      return PipLifecycleRev152.frameCenter(new float[]{var3[0] * 2.0F, var3[1] * 2.0F});
   }

   public static float fixedZoom(float var0, boolean var1) {
      return var1 ? 4.0F : var0;
   }

   public static float aperture(float var0) {
      return Float.isFinite(var0) ? Math.max(0.0F, Math.min(1.0F, var0 * 6.0F)) : 0.0F;
   }

   public static float earlyAim(float var0, float var1) {
      return var0 <= 0.0F && var1 > 0.0F ? 1.0E-4F : var0;
   }
}
