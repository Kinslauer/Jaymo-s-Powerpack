package vn.taczdof;

public final class ScopeRev24 {
   public static float[] range(float[] var0, int[] var1, float var2) {
      if (var0 != null && var0.length != 0 && Float.isFinite(var2) && !(var2 < 1.0F)) {
         int var3 = -1;
         float var4 = Float.POSITIVE_INFINITY;

         for (int var5 = 0; var5 < var0.length; var5++) {
            if (Float.isFinite(var0[var5]) && var0[var5] >= 1.0F) {
               float var6 = Math.abs(var0[var5] - var2);
               if (var6 < var4) {
                  var3 = var5;
                  var4 = var6;
               }
            }
         }

         if (var3 < 0) {
            return new float[0];
         }

         boolean var9 = var1 != null && var1.length == var0.length;
         float var10 = Float.POSITIVE_INFINITY;
         float var7 = 0.0F;

         for (int var8 = 0; var8 < var0.length; var8++) {
            if ((!var9 || var1[var8] == var1[var3]) && Float.isFinite(var0[var8]) && var0[var8] >= 1.0F) {
               var10 = Math.min(var10, var0[var8]);
               var7 = Math.max(var7, var0[var8]);
            }
         }

         if (Float.isFinite(var10) && !(var7 < 1.35F)) {
            if (var7 - var10 < 0.05F) {
               if (var7 <= 1.35F) {
                  return new float[0];
               }

               var10 = Math.max(1.3F, var7 * 0.5F);
            }

            return var7 - var10 >= 0.05F ? new float[]{var10, var7} : new float[0];
         } else {
            return new float[0];
         }
      } else {
         return new float[0];
      }
   }

   public static int[] views(float[] var0) {
      return new int[var0.length];
   }

   public static float blend(float var0, float var1, float var2) {
      return PipTransitionRev110.blend(var0);
   }
}
