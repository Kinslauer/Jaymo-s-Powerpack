package vn.taczdof;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class LensTimingRev48 {
   private static Field shaderField;
   private static Method uniformGetter;
   private static Method setter;
   private static Object previousShader;
   private static boolean logged;
   private static boolean enabled;

   public static void configure(boolean var0) {
      enabled = var0;
   }

   public static float aperture(float var0) {
      return PipTransitionRev110.aperture(var0);
   }

   public static float zoomFactor(float var0, float var1) {
      return PipZoomRev111.inverse(var0, var1);
   }

   public static void nativeUniform() {
      try {
         if (shaderField == null) {
            Class var0 = Class.forName("com.tacz.guns.client.renderer.scope.ScopeLensRenderer");
            ThermalAlignRev67.uniform(var0);
            shaderField = var0.getDeclaredField("shader");
            shaderField.setAccessible(true);
         }

         Object var7 = shaderField.get(null);
         if (var7 == null) {
            return;
         }

         if (var7 != previousShader) {
            previousShader = var7;
            uniformGetter = null;
            setter = null;

            for (Method var4 : var7.getClass().getMethods()) {
               if (var4.getParameterCount() == 1
                  && var4.getParameterTypes()[0] == String.class
                  && var4.getReturnType().getName().equals("com.mojang.blaze3d.shaders.Uniform")) {
                  uniformGetter = var4;
                  break;
               }
            }
         }

         if (uniformGetter == null) {
            return;
         }

         Object var8 = uniformGetter.invoke(var7, "OverhaulInvZoom");
         if (var8 == null) {
            return;
         }

         if (setter == null) {
            try {
               setter = var8.getClass().getMethod("set", float.class);
            } catch (NoSuchMethodException var5) {
               setter = var8.getClass().getMethod("set", float.class);
            }
         }

         float var9 = 1.0F;
         if (enabled && ThermalDofBridge.thermalPipRev48()) {
            var9 = zoomFactor(DofClientEvents.lastAim(), DofClientEvents.lastZoom());
         }

         setter.invoke(var8, PipLifecycleRev152.nativeInverse(var9, var7, uniformGetter));
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var6) {
         if (!logged) {
            logged = true;
            System.err.println("[TaCZ Overhaul] Native thermal PiP uniform unavailable: " + var6);
         }
      }
   }
}
