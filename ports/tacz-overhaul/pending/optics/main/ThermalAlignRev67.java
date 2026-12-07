package vn.taczdof;

import java.lang.reflect.Method;

public final class ThermalAlignRev67 {
   private static float u = -1.0F;
   private static float v = -1.0F;
   private static long stamp;
   private static Object lastShader;
   private static Method getter;
   private static Method setter;
   private static boolean logged;

   public static void clear() {
      stamp = 0L;
   }

   public static void center(float var0, float var1) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && var0 >= 0.0F && var0 <= 1.0F && var1 >= 0.0F && var1 <= 1.0F) {
         u = var0;
         v = var1;
         stamp = System.nanoTime();
      }
   }

   public static void uniform(Object var0) {
      try {
         if (var0 == null) {
            return;
         }

         if (var0 != lastShader) {
            lastShader = var0;
            getter = null;
            setter = null;

            for (Method var4 : var0.getClass().getMethods()) {
               if (var4.getParameterCount() == 1
                  && var4.getParameterTypes()[0] == String.class
                  && var4.getReturnType().getName().equals("com.mojang.blaze3d.shaders.Uniform")) {
                  getter = var4;
                  break;
               }
            }
         }

         if (getter == null) {
            return;
         }

         Object var7 = getter.invoke(var0, "OverhaulReticleCenter");
         if (var7 == null) {
            return;
         }

         if (setter == null) {
            for (Method var5 : var7.getClass().getMethods()) {
               if (var5.getParameterCount() == 2
                  && var5.getParameterTypes()[0] == float.class
                  && var5.getParameterTypes()[1] == float.class
                  && var5.getReturnType() == void.class
                  && (var5.getName().equals("set") || var5.getName().equals("set"))) {
                  setter = var5;
                  break;
               }
            }

            if (setter == null) {
               for (Method var15 : var7.getClass().getMethods()) {
                  if (var15.getParameterCount() == 2
                     && var15.getParameterTypes()[0] == float.class
                     && var15.getParameterTypes()[1] == float.class
                     && var15.getReturnType() == void.class) {
                     setter = var15;
                     break;
                  }
               }
            }
         }

         if (setter != null) {
            boolean var10 = stamp != 0L && System.nanoTime() - stamp < 250000000L;
            setter.invoke(var7, var10 ? u : -1.0F, var10 ? v : -1.0F);
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var6) {
         if (!logged) {
            logged = true;
            System.err.println("[TaCZ Overhaul] Thermal center fallback: " + var6);
         }
      }
   }
}
