package vn.persistentballistics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

public final class ShotgunBreaching {
   private static final Map<Object, Map<ShotgunBreaching.ShotKey, ShotgunBreaching.Volley>> SHOTS = new WeakHashMap<>();
   private static final Map<String, Integer> PELLET_CACHE = new HashMap<>();
   private static boolean warned;

   private ShotgunBreaching() {
   }

   public static boolean onPelletHit(Object var0) {
      IronDoorBreachingFix.onPelletHit(var0);

      try {
         if (var0 == null) {
            return false;
         }

         Object var1 = invoke(var0, "getState");
         Object var2 = invoke(var1, "getBlock", "getBlock");
         if (!isFullDoor(var2)) {
            return false;
         }

         Object var3 = invoke(var0, "getAmmo");
         if (var3 != null && !ExplosiveAmmoBypass.shouldBypass(var3)) {
            Object var4 = invoke(var3, "getGunId");
            if (var4 == null) {
               return false;
            }

            int var5 = getPellets(var4);
            if (var5 >= 2 && var5 <= 128) {
               Object var6 = invoke(var0, "getLevel");
               Object var7 = invoke(var0, "getHitResult");
               Object var8 = invoke(var7, "getBlockPos", "getBlockPos");
               if (var6 != null && var8 != null) {
                  Object var9 = String.valueOf(var1).contains("half=upper") ? invoke(var8, "below", "below") : var8;
                  if (var9 == null) {
                     return false;
                  }

                  String var10 = String.valueOf(var2).toLowerCase(Locale.ROOT);
                  if (isIron(var10)) {
                     return false;
                  }

                  if (!isWood(var10)) {
                     return false;
                  }

                  long var11 = gameTime(var6);
                  Object var13 = invoke(var3, "getOwner", "getOwner");
                  String var14 = var13 == null ? "no-owner" : String.valueOf(invoke(var13, "getUUID", "getUUID"));
                  long var15 = var11 - Math.max(0, bulletAge(var3));
                  String var17 = String.valueOf(invoke(var9, "asLong", "asLong"));
                  ShotgunBreaching.ShotKey var18 = new ShotgunBreaching.ShotKey(var14, var4.toString(), var15, var17);
                  Object var19 = invoke(var3, "getUUID", "getUUID");
                  if (var19 == null) {
                     var19 = invoke(var3, "getId", "getId");
                  }

                  if (var19 == null) {
                     return false;
                  }

                  boolean var20 = false;
                  synchronized (SHOTS) {
                     Map<ShotgunBreaching.ShotKey, ShotgunBreaching.Volley> var22 = SHOTS.computeIfAbsent(var6, var0x -> new HashMap<>());
                     if (var22.size() > 256) {
                        var22.entrySet().removeIf(var2x -> var11 - ((ShotgunBreaching.Volley)var2x.getValue()).lastTick > 50L);
                     }

                     if (var22.size() > 256) {
                        var22.clear();
                     }

                     ShotgunBreaching.Volley var23 = var22.computeIfAbsent(var18, var0x -> new ShotgunBreaching.Volley());
                     var23.lastTick = var11;
                     if (!var23.done && var23.bullets.add(var19) && var23.bullets.size() >= var5) {
                        var23.done = true;
                        var20 = true;
                     }
                  }

                  return !var20 ? false : destroyWoodDoor(var6, var9, var13);
               } else {
                  return false;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } catch (Throwable var26) {
         if (!warned) {
            warned = true;
            System.err.println("[PersistentBallistics] ShotgunBreaching unavailable: " + var26);
         }

         return false;
      }
   }

   private static boolean isFullDoor(Object var0) {
      if (var0 == null) {
         return false;
      }

      for (Class var1 = var0.getClass(); var1 != null; var1 = var1.getSuperclass()) {
         if (var1.getSimpleName().equals("DoorBlock")) {
            return true;
         }
      }

      return false;
   }

   private static boolean isIron(String var0) {
      return var0.contains("iron_door") || var0.contains("steel_door") || var0.contains("metal_door");
   }

   private static boolean isWood(String var0) {
      return !var0.contains("iron_door") && !var0.contains("steel_door") && !var0.contains("metal_door")
         ? var0.contains("oak_door")
            || var0.contains("spruce_door")
            || var0.contains("birch_door")
            || var0.contains("jungle_door")
            || var0.contains("acacia_door")
            || var0.contains("mangrove_door")
            || var0.contains("cherry_door")
            || var0.contains("bamboo_door")
            || var0.contains("crimson_door")
            || var0.contains("warped_door")
            || var0.contains("wooden_door")
            || var0.contains("wood_door")
         : false;
   }

   private static int getPellets(Object var0) {
      String var1 = var0.toString();
      Integer var2 = PELLET_CACHE.get(var1);
      if (var2 != null) {
         return var2;
      }

      try {
         Class var3 = Class.forName("com.tacz.guns.api.TimelessAPI");

         for (Method var7 : var3.getMethods()) {
            if (var7.getName().equals("getCommonGunIndex")
               && var7.getParameterCount() == 1
               && var7.getParameterTypes()[0].isInstance(var0)
               && var7.invoke(null, var0) instanceof Optional var9
               && !var9.isEmpty()) {
               Object var10 = invoke(var9.get(), "getBulletData");
               if (var10 != null && invoke(var10, "getBulletAmount") instanceof Number var12) {
                  int var13 = var12.intValue();
                  if (var13 > 0 && var13 <= 128) {
                     PELLET_CACHE.put(var1, var13);
                     return var13;
                  }
               }
            }
         }
      } catch (ReflectiveOperationException var14) {
      }

      return 1;
   }

   private static int bulletAge(Object var0) {
      for (Class var1 = var0.getClass(); var1 != null; var1 = var1.getSuperclass()) {
         for (String var5 : new String[]{"tickCount", "tickCount"}) {
            try {
               Field var6 = var1.getDeclaredField(var5);
               var6.setAccessible(true);
               return var6.getInt(var0);
            } catch (ReflectiveOperationException var7) {
            }
         }
      }

      return 0;
   }

   private static long gameTime(Object var0) {
      return invoke(var0, "getGameTime", "getGameTime") instanceof Number var2 ? var2.longValue() : System.currentTimeMillis() / 50L;
   }

   private static boolean destroyWoodDoor(Object var0, Object var1, Object var2) {
      for (String var6 : new String[]{"destroyBlock", "destroyBlock", "destroyBlock", "destroyBlock"}) {
         for (Method var10 : var0.getClass().getMethods()) {
            if (var10.getName().equals(var6) && var10.getParameterCount() >= 2 && var10.getParameterCount() <= 4) {
               Class[] var11 = var10.getParameterTypes();
               if (var11[0].isInstance(var1) && var11[1] == boolean.class) {
                  try {
                     Object[] var12 = new Object[var11.length];
                     var12[0] = var1;
                     var12[1] = true;
                     if (var11.length > 2) {
                        var12[2] = var2 != null && var11[2].isInstance(var2) ? var2 : null;
                     }

                     if (var11.length > 3) {
                        var12[3] = 512;
                     }

                     if (!(var10.invoke(var0, var12) instanceof Boolean var14 && !var14)) {
                        clearWound(var0, var1);
                        Object var16 = invoke(var1, "above", "above");
                        if (var16 != null) {
                           clearWound(var0, var16);
                        }

                        return true;
                     }
                  } catch (ReflectiveOperationException | IllegalArgumentException var15) {
                  }
               }
            }
         }
      }

      return false;
   }

   private static void clearWound(Object var0, Object var1) {
      try {
         Class var2 = Class.forName("vn.persistentballistics.BlockHpData");
         Object var3 = var2.getMethod("get", var0.getClass()).invoke(null, var0);

         for (Method var7 : var2.getMethods()) {
            if (var7.getName().equals("clear") && var7.getParameterCount() == 1 && var7.getParameterTypes()[0].isInstance(var1)) {
               var7.invoke(var3, var1);
               return;
            }
         }
      } catch (Throwable var8) {
      }
   }

   private static void openIron(Object var0, Object var1) {
      Object var2 = invoke(var1, "above", "above");
      if (var2 != null) {
         setDoorOpen(var0, var1);
         setDoorOpen(var0, var2);
      }
   }

   private static void setDoorOpen(Object var0, Object var1) {
      Object var2 = invoke(var0, "getBlockState", "getBlockState", var1);
      if (var2 != null && isFullDoor(invoke(var2, "getBlock", "getBlock"))) {
         Object var3 = invoke(var2, "getValues", "getProperties");
         if (var3 instanceof Iterable) {
            for (Object var6 : (Iterable)var3) {
               Object var7 = invoke(var6, "getName", "getName");
               if ("open".equals(var7)) {
                  Object var8 = invoke(var2, "getValue", "getValue", var6);
                  if (Boolean.TRUE.equals(var8)) {
                     return;
                  }

                  Object var9 = invoke(var2, "setValue", "setValue", var6, Boolean.TRUE);
                  if (var9 == null) {
                     return;
                  }

                  Object var10 = invoke(var0, "setBlock", "setBlock", var1, var9, 3);
                  if (!Boolean.FALSE.equals(var10) && var10 != null) {
                     updateWoundState(var0, var1, var9.toString());
                     return;
                  }

                  return;
               }
            }
         }
      }
   }

   private static void updateWoundState(Object var0, Object var1, String var2) {
      try {
         Class var3 = Class.forName("vn.persistentballistics.BlockHpData");
         Object var4 = null;

         for (Method var8 : var3.getMethods()) {
            if (var8.getName().equals("get")
               && Modifier.isStatic(var8.getModifiers())
               && var8.getParameterCount() == 1
               && var8.getParameterTypes()[0].isInstance(var0)) {
               var4 = var8.invoke(null, var0);
               break;
            }
         }

         if (var4 == null) {
            return;
         }

         Object var10 = invoke(var4, "get", var1);
         if (var10 == null) {
            return;
         }

         Field var11 = var10.getClass().getDeclaredField("state");
         var11.setAccessible(true);
         var11.set(var10, var2);
      } catch (Throwable var9) {
      }
   }

   private static boolean named(Method var0, String... var1) {
      for (String var5 : var1) {
         if (var0.getName().equals(var5)) {
            return true;
         }
      }

      return false;
   }

   private static Object invoke(Object var0, String var1, Object... var2) {
      return invoke(var0, new String[]{var1}, var2);
   }

   private static Object invoke(Object var0, String var1, String var2, Object... var3) {
      return invoke(var0, new String[]{var1, var2}, var3);
   }

   private static Object invoke(Object var0, String[] var1, Object... var2) {
      if (var0 == null) {
         return null;
      }

      for (Method var6 : var0.getClass().getMethods()) {
         if (named(var6, var1) && var6.getParameterCount() == var2.length) {
            Class[] var7 = var6.getParameterTypes();
            boolean var8 = true;

            for (int var9 = 0; var9 < var7.length; var9++) {
               if (var2[var9] != null) {
                  Class var10 = var7[var9].isPrimitive() ? primitiveWrapper(var7[var9]) : var7[var9];
                  if (!var10.isInstance(var2[var9])) {
                     var8 = false;
                     break;
                  }
               }
            }

            if (var8) {
               try {
                  return var6.invoke(var0, var2);
               } catch (ReflectiveOperationException | IllegalArgumentException var11) {
               }
            }
         }
      }

      return null;
   }

   private static Class<?> primitiveWrapper(Class<?> var0) {
      if (var0 == int.class) {
         return Integer.class;
      } else if (var0 == boolean.class) {
         return Boolean.class;
      } else if (var0 == long.class) {
         return Long.class;
      } else if (var0 == float.class) {
         return Float.class;
      } else {
         return var0 == double.class ? Double.class : var0;
      }
   }

   private record ShotKey(String shooter, String gunId, long fireTick, String door) {
   }

   private static final class Volley {
      final Set<Object> bullets = new HashSet<>();
      long lastTick;
      boolean done;
   }
}
