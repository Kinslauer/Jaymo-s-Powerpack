package vn.taczdof.limb;

import java.lang.reflect.Method;
import java.util.Optional;

public final class NativeUnjam182 {
   private static Object invoke(Object var0, String var1, Object... var2) throws Exception {
      for (Method var6 : var0.getClass().getMethods()) {
         if (var6.getName().equals(var1) && var6.getParameterCount() == var2.length) {
            try {
               return var6.invoke(var0, var2);
            } catch (IllegalArgumentException var8) {
            }
         }
      }

      throw new NoSuchMethodException(var1);
   }

   private static Object machine(Object var0) throws Exception {
      Class var1 = Class.forName("com.tacz.guns.api.TimelessAPI");

      for (Method var5 : var1.getMethods()) {
         if (var5.getName().equals("getGunDisplay") && var5.getParameterCount() == 1 && var5.getParameterTypes()[0].isInstance(var0)) {
            Object var6 = ((Optional)var5.invoke(null, var0)).orElse(null);
            return var6 == null ? null : invoke(var6, "getAnimationStateMachine");
         }
      }

      return null;
   }

   private static String id(Object var0) throws Exception {
      Class var1 = Class.forName("com.tacz.guns.api.item.IGun");

      for (Method var5 : var1.getMethods()) {
         if (var5.getName().equals("getIGunOrNull") && var5.getParameterCount() == 1) {
            Object var6 = var5.invoke(null, var0);
            return var6 == null ? "" : String.valueOf(invoke(var6, "getGunId", var0));
         }
      }

      return "";
   }

   private static boolean nativeClip(String var0, Object var1) throws Exception {
      return var0.startsWith("tacz:") && Boolean.TRUE.equals(invoke(invoke(var1, "getAnimationController"), "containPrototype", "unjam"));
   }

   public static boolean start(String var0, Object var1) {
      try {
         if (!var0.startsWith("tacz:")) {
            return false;
         }

         Object var2 = machine(var1);
         if (var2 != null && nativeClip(var0, var2)) {
            invoke(var2, "trigger", "unjam");
            return true;
         }
      } catch (Exception | LinkageError var3) {
      }

      return false;
   }

   public static boolean matches(String var0, Object var1) {
      try {
         String var2 = id(var1);
         if (var2.startsWith("tacz:")) {
            Object var3 = machine(var1);
            if (var3 != null && nativeClip(var2, var3)) {
               return var0.contains("unjam");
            }
         }
      } catch (Exception | LinkageError var4) {
      }

      return var0.contains("inspect");
   }
}
