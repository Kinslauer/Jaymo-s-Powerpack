package vn.persistentballistics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class IronDoorStateCompat {
   private static final Set<String> REPORTED = new HashSet<>();

   private IronDoorStateCompat() {
   }

   private static void report(String var0, String var1) {
      synchronized (REPORTED) {
         if (REPORTED.add(var0) && REPORTED.size() <= 16) {
            System.err.println("[PersistentBallistics][IronBreaching] " + var1);
         }
      }
   }

   private static boolean compatible(Class<?> var0, Object var1) {
      if (var1 == null) {
         return !var0.isPrimitive();
      }

      if (var0.isPrimitive()) {
         if (var0 == int.class) {
            var0 = Integer.class;
         } else if (var0 == boolean.class) {
            var0 = Boolean.class;
         } else if (var0 == long.class) {
            var0 = Long.class;
         } else if (var0 == float.class) {
            var0 = Float.class;
         } else if (var0 == double.class) {
            var0 = Double.class;
         } else if (var0 == byte.class) {
            var0 = Byte.class;
         } else if (var0 == short.class) {
            var0 = Short.class;
         } else if (var0 == char.class) {
            var0 = Character.class;
         }
      }

      return var0.isInstance(var1);
   }

   private static Object invoke(Object var0, String[] var1, Object... var2) {
      if (var0 == null) {
         return null;
      }

      for (Class var3 = var0.getClass(); var3 != null; var3 = var3.getSuperclass()) {
         Method[] var4 = var3.getDeclaredMethods();

         for (String var8 : var1) {
            for (Method var12 : var4) {
               if (var12.getName().equals(var8) && var12.getParameterCount() == var2.length) {
                  boolean var13 = true;
                  Class[] var14 = var12.getParameterTypes();

                  for (int var15 = 0; var15 < var14.length; var15++) {
                     if (!compatible(var14[var15], var2[var15])) {
                        var13 = false;
                        break;
                     }
                  }

                  if (var13) {
                     try {
                        var12.trySetAccessible();
                        return var12.invoke(var0, var2);
                     } catch (ReflectiveOperationException | RuntimeException var17) {
                     }
                  }
               }
            }
         }
      }

      for (Method var21 : var0.getClass().getMethods()) {
         for (String var25 : var1) {
            if (var21.getName().equals(var25) && var21.getParameterCount() == var2.length) {
               boolean var26 = true;

               for (int var27 = 0; var27 < var2.length; var27++) {
                  if (!compatible(var21.getParameterTypes()[var27], var2[var27])) {
                     var26 = false;
                     break;
                  }
               }

               if (var26) {
                  try {
                     return var21.invoke(var0, var2);
                  } catch (ReflectiveOperationException | RuntimeException var16) {
                  }
               }
            }
         }
      }

      return null;
   }

   private static String nameOf(Object var0) {
      if (var0 == null) {
         return "";
      }

      String var1 = String.valueOf(var0);
      int var2 = var1.indexOf("name=");
      if (var2 < 0) {
         Object var5 = invoke(var0, new String[]{"getName", "getName"});
         return var5 instanceof String && !((String)var5).isEmpty() ? (String)var5 : var1;
      }

      int var3 = var2 + 5;
      int var4 = var3;

      while (var4 < var1.length() && var1.charAt(var4) != ',' && var1.charAt(var4) != '}' && var1.charAt(var4) != ' ') {
         var4++;
      }

      return var1.substring(var3, var4);
   }

   private static Object byName(Object var0, String var1) {
      if (var0 instanceof Map) {
         var0 = ((Map)var0).keySet();
      }

      if (var0 instanceof Collection) {
         for (Object var3 : (Collection)var0) {
            if (var1.equalsIgnoreCase(nameOf(var3))) {
               return var3;
            }
         }
      }

      return null;
   }

   public static Object property(Object var0, String var1) {
      if (var0 != null && var1 != null) {
         Object var2 = byName(invoke(var0, new String[]{"getProperties", "getValues"}), var1);
         if (var2 != null) {
            return var2;
         }

         var2 = byName(invoke(var0, new String[]{"getValues", "m_61157_"}), var1);
         if (var2 != null) {
            return var2;
         }

         Object var3 = invoke(var0, new String[]{"getBlock", "getBlock"});
         Object var4 = invoke(var3, new String[]{"getStateDefinition", "getStateDefinition"});
         if (var4 == null && var3 != null) {
            for (Method var8 : var3.getClass().getMethods()) {
               if (var8.getParameterCount() == 0 && var8.getReturnType().getName().equals("net.minecraft.world.level.block.state.StateDefinition")) {
                  try {
                     var4 = var8.invoke(var3);
                     break;
                  } catch (ReflectiveOperationException | RuntimeException var13) {
                  }
               }
            }
         }

         var2 = invoke(var4, new String[]{"getProperty", "getProperty"}, var1);
         if (var2 != null) {
            return var2;
         }

         var2 = byName(invoke(var4, new String[]{"getProperties", "m_61085_"}), var1);
         if (var2 != null) {
            return var2;
         }

         try {
            Class var17 = Class.forName("net.minecraft.world.level.block.state.properties.BlockStateProperties");

            for (Field var9 : var17.getDeclaredFields()) {
               if (Modifier.isStatic(var9.getModifiers()) && var9.getType().getName().contains("state.properties")) {
                  try {
                     var9.trySetAccessible();
                     Object var10 = var9.get(null);
                     if (var1.equalsIgnoreCase(nameOf(var10))) {
                        return var10;
                     }
                  } catch (ReflectiveOperationException | RuntimeException var11) {
                  }
               }
            }
         } catch (ClassNotFoundException var12) {
         }

         return null;
      } else {
         return null;
      }
   }

   private static Object levelState(Object var0, Object var1) {
      return invoke(var0, new String[]{"getBlockState", "getBlockState"}, var1);
   }

   public static boolean openAt(Object var0, Object var1) {
      if (var0 != null && var1 != null) {
         try {
            Object var2 = levelState(var0, var1);
            if (var2 == null) {
               return false;
            }

            String var3 = (var2 + " " + invoke(var2, new String[]{"getBlock", "getBlock"})).toLowerCase(Locale.ROOT);
            if (!var3.contains("iron_door") && !var3.contains("irondoor") && !var3.contains("steel_door") && !var3.contains("metal_door")) {
               return false;
            }

            Object var4 = property(var2, "open");
            if (var4 == null) {
               report("no-property", "Could not resolve OPEN for " + var2 + " at " + var1);
               return false;
            }

            Object var5 = invoke(var2, new String[]{"getValue", "getValue"}, var4);
            if (Boolean.TRUE.equals(var5)) {
               return true;
            }

            Object var6 = invoke(var2, new String[]{"setValue", "setValue"}, var4, Boolean.TRUE);
            if (var6 == null) {
               report("setvalue", "Could not set OPEN=true on " + var2);
               return false;
            }

            Object var7 = invoke(var0, new String[]{"setBlock", "setBlock"}, var1, var6, 3);
            Object var8 = levelState(var0, var1);
            if (var8 != null) {
               Object var9 = invoke(var8, new String[]{"getValue", "getValue"}, var4);
               if (Boolean.TRUE.equals(var9) || String.valueOf(var8).contains("open=true")) {
                  return true;
               }
            }

            if (Boolean.TRUE.equals(var7)) {
               return true;
            }

            report("setblock", "OPEN state was not committed at " + var1 + " result=" + var7);
         } catch (RuntimeException var10) {
            report("runtime", "Iron door state update failed: " + var10.getClass().getSimpleName() + ": " + var10.getMessage());
         }

         return false;
      } else {
         return false;
      }
   }
}
