package vn.taczdof;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ScopeAimRev20 {
   private static final Map<Class<?>, ScopeAimRev20.Access> CACHE = new HashMap<>();
   private static Method projection;
   private static boolean warned;

   private static Field field(Class<?> var0, String var1) throws ReflectiveOperationException {
      for (Class var2 = var0; var2 != null; var2 = var2.getSuperclass()) {
         try {
            Field var3 = var2.getDeclaredField(var1);
            var3.setAccessible(true);
            return var3;
         } catch (NoSuchFieldException var4) {
         }
      }

      throw new NoSuchFieldException(var1);
   }

   private static ScopeAimRev20.Access access(Class<?> var0) throws ReflectiveOperationException {
      ScopeAimRev20.Access var1 = CACHE.get(var0);
      if (var1 != null) {
         return var1;
      }

      Method var2 = null;

      for (Class var3 = var0; var3 != null && var2 == null; var3 = var3.getSuperclass()) {
         for (Method var7 : var3.getDeclaredMethods()) {
            if (var7.getName().equals("getBedrockPartCenter") && var7.getParameterCount() == 2) {
               var2 = var7;
               break;
            }
         }
      }

      if (var2 == null) {
         throw new NoSuchMethodException("getBedrockPartCenter");
      }

      var2.setAccessible(true);
      var1 = new ScopeAimRev20.Access(field(var0, "isScopeOcular"), field(var0, "ocularNodePaths"), field(var0, "divisionNodePaths"), var2);
      CACHE.put(var0, var1);
      return var1;
   }

   private static double f(Object var0, String var1) throws ReflectiveOperationException {
      return ((Number)var0.getClass().getMethod(var1).invoke(var0)).doubleValue();
   }

   private static float[] uv(Object var0, Object var1) throws ReflectiveOperationException {
      double var2 = f(var1, "x");
      double var4 = f(var1, "y");
      double var6 = f(var1, "z");
      double var8 = f(var0, "m03") * var2 + f(var0, "m13") * var4 + f(var0, "m23") * var6 + f(var0, "m33");
      return Double.isFinite(var8) && !(var8 <= 1.0E-4)
         ? new float[]{
            (float)(0.5 + 0.5 * (f(var0, "m00") * var2 + f(var0, "m10") * var4 + f(var0, "m20") * var6 + f(var0, "m30")) / var8),
            (float)(0.5 + 0.5 * (f(var0, "m01") * var2 + f(var0, "m11") * var4 + f(var0, "m21") * var6 + f(var0, "m31")) / var8)
         }
         : null;
   }

   public static void capture(Object var0, Object var1, Object var2, boolean var3) {
      if (true && var2 instanceof Enum var4 && var4.name().startsWith("FIRST_PERSON")) {
         try {
            ScopeAimRev20.Access var5 = access(var0.getClass());
            List var6 = (List)var5.scopes.get(var0);
            List var7 = (List)var5.ocular.get(var0);
            List var8 = (List)var5.division.get(var0);
            if (projection == null) {
               projection = Class.forName("com.mojang.blaze3d.systems.RenderSystem").getMethod("getProjectionMatrix");
            }

            Object var9 = projection.invoke(null);
            double var10 = f(var9, "m11") / f(var9, "m00");

            for (int var12 = 0; var12 < Math.min(var6.size(), var7.size()); var12++) {
               if (Boolean.TRUE.equals(var6.get(var12)) && var7.get(var12) instanceof List var14 && !var14.isEmpty()) {
                  float[] var15 = uv(var9, var5.center.invoke(var0, var1, var14));
                  if (var15 != null) {
                     if (var12 < var8.size() && var8.get(var12) instanceof List var16 && !var16.isEmpty()) {
                        float[] var19 = uv(var9, var5.center.invoke(var0, var1, var16));
                        if (var19 != null && Math.hypot(var19[0] - var15[0], var19[1] - var15[1]) < 0.06) {
                           var15 = var19;
                        }
                     }

                     float var10000 = var15[0];
                     float var10001 = var15[1];
                     OpticsRev49.center(var15[0], var15[1], var10);
                     FreeAimShotRev18.opticalCenter(var10000, var10001, var10);
                     return;
                  }
               }
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var18) {
            if (!warned) {
               warned = true;
               System.err.println("[TaCZ Overhaul][SCOPE_AIM_REV20] optical pivot unavailable, using Free Aim projection: " + var18);
            }
         }
      }
   }

   public static void captureSight(Object var0, Object var1, Object var2, boolean var3) {
      if (true && var2 instanceof Enum var4 && var4.name().startsWith("FIRST_PERSON")) {
         try {
            ScopeAimRev20.Access var5 = access(var0.getClass());
            List var6 = (List)var5.scopes.get(var0);
            List var7 = (List)var5.ocular.get(var0);
            List var8 = (List)var5.division.get(var0);
            if (projection == null) {
               projection = Class.forName("com.mojang.blaze3d.systems.RenderSystem").getMethod("getProjectionMatrix");
            }

            Object var9 = projection.invoke(null);
            double var10 = f(var9, "m11") / f(var9, "m00");

            for (int var12 = 0; var12 < Math.min(var6.size(), var7.size()); var12++) {
               if (Boolean.FALSE.equals(var6.get(var12)) && var7.get(var12) instanceof List var14 && !var14.isEmpty()) {
                  float[] var15 = uv(var9, var5.center.invoke(var0, var1, var14));
                  if (var15 != null) {
                     if (var12 < var8.size() && var8.get(var12) instanceof List var16 && !var16.isEmpty()) {
                        float[] var19 = uv(var9, var5.center.invoke(var0, var1, var16));
                        if (var19 != null && Math.hypot(var19[0] - var15[0], var19[1] - var15[1]) < 0.06) {
                           var15 = var19;
                        }
                     }

                     float var10000 = var15[0];
                     float var10001 = var15[1];
                     OpticsRev49.center(var15[0], var15[1], var10);
                     return;
                  }
               }
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var18) {
            if (!warned) {
               warned = true;
               System.err.println("[TaCZ Overhaul][SCOPE_AIM_REV20] optical pivot unavailable, using Free Aim projection: " + var18);
            }
         }
      }
   }

   private record Access(Field scopes, Field ocular, Field division, Method center) {
   }
}
