package vn.taczdof.mag;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

public final class MagThumbnail {
   public static final int SIZE = 64;

   public static BufferedImage bake(List<MagThumbnail.V> var0, BufferedImage var1) {
      if (var1 != null && var0.size() >= 4 && var0.size() % 4 == 0 && var0.size() <= 65536) {
         double[][] var2 = new double[var0.size()][5];
         double var3 = Double.POSITIVE_INFINITY;
         double var5 = var3;
         double var7 = -var3;
         double var9 = -var3;

         for (int var11 = 0; var11 < var2.length; var11++) {
            MagThumbnail.V var12 = (MagThumbnail.V)var0.get(var11);
            double var13 = 0.866 * var12.x + 0.5 * var12.z;
            double var15 = -0.5 * var12.x + 0.866 * var12.z;
            double var17 = -0.94 * var12.y + 0.342 * var15;
            double var19 = 0.342 * var12.y + 0.94 * var15;
            if (!Double.isFinite(var13 + var17 + var19 + var12.u + var12.v)) {
               return null;
            }

            var2[var11] = new double[]{var13, var17, var19, var12.u, var12.v};
            var3 = Math.min(var3, var13);
            var7 = Math.max(var7, var13);
            var5 = Math.min(var5, var17);
            var9 = Math.max(var9, var17);
         }

         double var21 = Math.max(var7 - var3, var9 - var5);
         if (var21 < 1.0E-6) {
            return null;
         }

         double var22 = 58.0 / var21;

         for (double[] var18 : var2) {
            var18[0] = 32.0 + (var18[0] - (var3 + var7) / 2.0) * var22;
            var18[1] = 32.0 - (var18[1] - (var5 + var9) / 2.0) * var22;
            var18[2] *= var22;
         }

         BufferedImage var24 = new BufferedImage(64, 64, 2);
         double[] var25 = new double[4096];
         Arrays.fill(var25, Double.NEGATIVE_INFINITY);

         for (byte var27 = 0; var27 < var2.length; var27 += 4) {
            tri(var2[var27], var2[var27 + 1], var2[var27 + 2], var1, var24, var25);
            tri(var2[var27], var2[var27 + 2], var2[var27 + 3], var1, var24, var25);
         }

         for (int var28 = 0; var28 < 64; var28++) {
            for (int var29 = 0; var29 < 64; var29++) {
               if (var24.getRGB(var29, var28) >>> 24 > 0) {
                  return var24;
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static double edge(double[] var0, double[] var1, double var2, double var4) {
      return (var1[0] - var0[0]) * (var4 - var0[1]) - (var1[1] - var0[1]) * (var2 - var0[0]);
   }

   private static void tri(double[] var0, double[] var1, double[] var2, BufferedImage var3, BufferedImage var4, double[] var5) {
      double var6 = edge(var0, var1, var2[0], var2[1]);
      if (!(Math.abs(var6) < 1.0E-7)) {
         int var8 = Math.max(0, (int)Math.floor(Math.min(var0[0], Math.min(var1[0], var2[0]))));
         int var9 = Math.min(63, (int)Math.ceil(Math.max(var0[0], Math.max(var1[0], var2[0]))));
         int var10 = Math.max(0, (int)Math.floor(Math.min(var0[1], Math.min(var1[1], var2[1]))));
         int var11 = Math.min(63, (int)Math.ceil(Math.max(var0[1], Math.max(var1[1], var2[1]))));
         double var12 = (var1[1] - var0[1]) * (var2[2] - var0[2]) - (var1[2] - var0[2]) * (var2[1] - var0[1]);
         double var14 = (var1[2] - var0[2]) * (var2[0] - var0[0]) - (var1[0] - var0[0]) * (var2[2] - var0[2]);
         double var16 = var6;
         double var18 = Math.sqrt(var12 * var12 + var14 * var14 + var16 * var16);
         double var20 = 0.74 + 0.26 * Math.abs((var12 * 0.3 - var14 * 0.5 + var16 * 0.812) / Math.max(1.0E-9, var18));

         for (int var22 = var10; var22 <= var11; var22++) {
            for (int var23 = var8; var23 <= var9; var23++) {
               double var24 = edge(var1, var2, var23 + 0.5, var22 + 0.5) / var6;
               double var26 = edge(var2, var0, var23 + 0.5, var22 + 0.5) / var6;
               double var28 = 1.0 - var24 - var26;
               if (!(var24 < -1.0E-5) && !(var26 < -1.0E-5) && !(var28 < -1.0E-5)) {
                  double var30 = var24 * var0[2] + var26 * var1[2] + var28 * var2[2];
                  int var32 = var22 * 64 + var23;
                  if (!(var30 <= var5[var32])) {
                     int var33 = Math.max(0, Math.min(var3.getWidth() - 1, (int)((var24 * var0[3] + var26 * var1[3] + var28 * var2[3]) * var3.getWidth())));
                     int var34 = Math.max(0, Math.min(var3.getHeight() - 1, (int)((var24 * var0[4] + var26 * var1[4] + var28 * var2[4]) * var3.getHeight())));
                     int var35 = var3.getRGB(var33, var34);
                     if (var35 >>> 24 >= 16) {
                        int var36 = (int)((var35 >> 16 & 0xFF) * var20);
                        int var37 = (int)((var35 >> 8 & 0xFF) * var20);
                        int var38 = (int)((var35 & 0xFF) * var20);
                        var4.setRGB(var23, var22, var35 & 0xFF000000 | var36 << 16 | var37 << 8 | var38);
                        var5[var32] = var30;
                     }
                  }
               }
            }
         }
      }
   }

   public record V(float x, float y, float z, float u, float v) {
   }
}
