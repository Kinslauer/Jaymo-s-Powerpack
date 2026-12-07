package vn.taczdof;

import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.pojo.display.gun.ShellEjection;
import java.util.List;
import org.joml.Vector3f;

public final class CasingsDirection {
   private CasingsDirection() {
   }

   static double[] resolve(GunDisplayInstance var0) {
      if (var0 == null) {
         return new double[]{1.0, 0.0};
      }

      ShellEjection var1 = var0.getShellEjection();
      Vector3f var2 = var1 == null ? null : var1.getInitialVelocity();
      double var3 = var2 == null ? 0.0 : var2.x();
      double var5 = var2 == null ? 0.0 : var2.y();
      double var7 = var2 == null ? 0.0 : -var2.z();
      double var9 = 0.0;
      boolean var11 = false;

      try {
         BedrockGunModel var12 = var0.getGunModel();
         BedrockPart var13 = var12 == null ? null : var12.getNode("shell");
         if (var13 == null && var12 != null) {
            var13 = var12.getNode("shell1");
         }

         if (var13 != null) {
            Object var14 = var12.getClass().getMethod("getBone", String.class).invoke(var12, var13.name);
            Object var15 = var12.getClass().getMethod("getBone", String.class).invoke(var12, "root");
            if (var14 != null && var15 != null) {
               List var16 = (List)var14.getClass().getMethod("getPivot").invoke(var14);
               List var17 = (List)var15.getClass().getMethod("getPivot").invoke(var15);
               var9 = -(((Number)var16.get(0)).doubleValue() - ((Number)var17.get(0)).doubleValue());
               var11 = true;
            }

            if (var2 != null) {
               double[] var29 = new double[]{-var3, -var5, -var7};
               rotate(var29, var13.xRot, var13.yRot, var13.zRot);
               var3 = -var29[0];
               var5 = -var29[1];
               var7 = -var29[2];
            }
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var24) {
      }

      if (!var11) {
         try {
            Object var25 = var0.getClass().getMethod("getExternalGunModel").invoke(var0);
            if (var25 != null) {
               Object var26 = var25.getClass().getMethod("displayInstance").invoke(var25);
               int[] var27 = (int[])var26.getClass().getMethod("shellOriginBones").invoke(var26);
               Object var28 = var25.getClass().getMethod("model").invoke(var25);
               Object[] var30 = (Object[])var28.getClass().getMethod("bones").invoke(var28);
               if (var27.length > 0 && var27[0] >= 0 && var27[0] < var30.length && var2 != null) {
                  Object var31 = var30[var27[0]];
                  Vector3f var18 = (Vector3f)var31.getClass().getMethod("bindEulerRotation").invoke(var31);

                  try {
                     Object var19 = var26.getClass().getMethod("getBone", int.class).invoke(var26, var27[0]);
                     if (var19.getClass().getField("rotationInEuler").get(var19) instanceof Vector3f var21) {
                        var18 = var21;
                     }
                  } catch (ReflectiveOperationException | RuntimeException var22) {
                  }

                  double[] var32 = new double[]{-var3, -var5, -var7};
                  rotate(var32, var18.x(), var18.y(), var18.z());
                  var3 = -var32[0];
                  var5 = -var32[1];
                  var7 = -var32[2];
               }
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var23) {
         }
      }

      return choose(var3, var7, var5, var9, var2 != null);
   }

   static double[] choose(double var0, double var2, double var4, double var6, boolean var8) {
      if (Double.isFinite(var0) && Double.isFinite(var2) && Double.isFinite(var4)) {
         if (var8 && Math.abs(var4) > 0.05 && Math.hypot(var0, var2) < Math.abs(var4) * 0.3) {
            return new double[]{0.0, 0.0};
         } else if (Math.abs(var0) > 0.05) {
            return new double[]{Math.copySign(1.0, var0), 0.0};
         } else if (Math.abs(var6) > 0.3) {
            return new double[]{Math.copySign(1.0, var6), 0.0};
         } else {
            return var8 && Math.abs(var2) > 0.05 ? new double[]{0.0, Math.copySign(1.0, var2)} : new double[]{1.0, 0.0};
         }
      } else {
         return new double[]{1.0, 0.0};
      }
   }

   static void rotate(double[] var0, double var1, double var3, double var5) {
      double var7 = var0[1] * Math.cos(var1) - var0[2] * Math.sin(var1);
      double var9 = var0[1] * Math.sin(var1) + var0[2] * Math.cos(var1);
      var0[1] = var7;
      var0[2] = var9;
      var7 = var0[0] * Math.cos(var3) + var0[2] * Math.sin(var3);
      var9 = -var0[0] * Math.sin(var3) + var0[2] * Math.cos(var3);
      var0[0] = var7;
      var0[2] = var9;
      var7 = var0[0] * Math.cos(var5) - var0[1] * Math.sin(var5);
      var9 = var0[0] * Math.sin(var5) + var0[1] * Math.cos(var5);
      var0[0] = var7;
      var0[1] = var9;
   }

   static double[] offset(double[] var0, double var1, double var3, double var5) {
      double var7;
      double var9;
      if (Math.abs(var0[0]) > 0.5) {
         var7 = Math.copySign(0.38 + 0.66 * var5, var0[0]);
         var9 = 0.04 + (var3 - 0.5) * 0.9;
      } else {
         var7 = (var3 - 0.5) * 0.44;
         var9 = (var0[1] < -0.5 ? -1 : 1) * (0.18 + 0.52 * var5);
      }

      return new double[]{-var7 * Math.cos(var1) - var9 * Math.sin(var1), -var7 * Math.sin(var1) + var9 * Math.cos(var1)};
   }
}
