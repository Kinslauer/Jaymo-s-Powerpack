package vn.persistentballistics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class IronDoorBreachingFix {
   private static final Set<String> DIAGNOSTICS = new HashSet<>();

   private IronDoorBreachingFix() {
   }

   public static void onPelletHit(Object var0) {
      if (var0 != null) {
         try {
            Object var1 = call(var0, new String[]{"getAmmo"});
            if (var1 != null && !explosive(var1)) {
               Object var2 = call(var0, new String[]{"getLevel"});
               Object var3 = call(var0, new String[]{"getHitResult"});
               Object var4 = call(var3, new String[]{"getBlockPos", "getBlockPos"});
               if (var2 == null || var4 == null) {
                  once("event", "Missing level or hit position on AmmoHitBlockEvent");
               } else if (isServerLevel(var2)) {
                  Object var5 = call(var2, new String[]{"getBlockState", "getBlockState"}, var4);
                  if (var5 == null) {
                     var5 = call(var0, new String[]{"getState"});
                  }

                  if (ironDoor(var5)) {
                     if (!shotgun(var1)) {
                        Object var10 = call(var1, new String[]{"getGunId"});
                        Object var11 = call(var1, new String[]{"getAmmoId"});
                        once("unrecognized_shotgun", "Iron door hit but gun not recognized as shotgun (gun=" + var10 + ", ammo=" + var11 + ")");
                     } else {
                        Object var6 = isUpper(var5) ? call(var4, new String[]{"below", "below"}) : var4;
                        if (var6 == null) {
                           var6 = var4;
                        }

                        Object var7 = call(var6, new String[]{"above", "above"});
                        IronVolleyRev107.open(var2, var6, var1, var5);
                     }
                  }
               }
            }
         } catch (Throwable var9) {
            once("error_" + var9.getClass().getSimpleName(), "Iron door breaching exception: " + var9);
         }
      }
   }

   private static boolean isServerLevel(Object var0) {
      for (Class var1 = var0.getClass(); var1 != null; var1 = var1.getSuperclass()) {
         if (var1.getName().equals("net.minecraft.server.level.ServerLevel") || var1.getSimpleName().equals("ServerLevel")) {
            return true;
         }
      }

      return false;
   }

   private static boolean ironDoor(Object var0) {
      if (var0 == null) {
         return false;
      }

      Object var1 = call(var0, new String[]{"getBlock", "getBlock"});
      if (var1 == null) {
         return false;
      }

      String var2 = (" " + var1 + " " + var0).toLowerCase(Locale.ROOT);
      return var2.contains("iron_door") || var2.contains("steel_door") || var2.contains("metal_door") || var2.contains("irondoor");
   }

   private static boolean isUpper(Object var0) {
      Object var1 = property(var0, "half");
      if (var1 != null) {
         Object var2 = call(var0, new String[]{"getValue", "getValue"}, var1);
         if (var2 != null) {
            return var2.toString().toLowerCase(Locale.ROOT).contains("upper");
         }
      }

      return var0.toString().toLowerCase(Locale.ROOT).contains("half=upper");
   }

   private static boolean openAt(Object var0, Object var1) {
      return IronDoorStateCompat.openAt(var0, var1);
   }

   private static Object property(Object var0, String var1) {
      return IronDoorStateCompat.property(var0, var1);
   }

   private static boolean shotgun(Object var0) {
      Object var1 = call(var0, new String[]{"getGunId"});
      Object var2 = call(var0, new String[]{"getAmmoId"});
      if (var1 == null) {
         return false;
      }

      String var3 = String.valueOf(var1).toLowerCase(Locale.ROOT);
      String var4 = String.valueOf(var2).toLowerCase(Locale.ROOT);
      if (matchesShotgunId(var3, var4)) {
         return true;
      }

      Object var5 = gunIndex(var1);
      if (var5 != null) {
         String var6 = String.valueOf(call(var5, new String[]{"getType"})).toLowerCase(Locale.ROOT);
         if (var6.contains("shotgun")) {
            return true;
         }

         Object var7 = call(var5, new String[]{"getBulletData"});
         Object var8 = call(var7, new String[]{"getBulletAmount"});
         if (var8 instanceof Number && ((Number)var8).intValue() > 1) {
            return true;
         }
      }

      return false;
   }

   private static boolean matchesShotgunId(String var0, String var1) {
      String[] var2 = new String[]{
         "shotgun",
         "m870",
         "m1014",
         "spas12",
         "spas_12",
         "saiga12",
         "saiga_12",
         "aa12",
         "aa_12",
         "ks23",
         "ks_23",
         "m1887",
         "m1897",
         "m590",
         "m500",
         "mossberg",
         "remington870",
         "benelli",
         "double_barrel",
         "sawed_off",
         "ithaca",
         "striker12",
         "origin12",
         "dbs",
         "s12k",
         "usas12"
      };
      String[] var3 = new String[]{"12_gauge", "12ga", "12g_", "12gauge", "12-70", "12_70", "buckshot", "shotgun_shell", "20_gauge", "20ga", "410_bore"};

      for (String var7 : var2) {
         if (var0.contains(var7)) {
            return true;
         }
      }

      for (String var11 : var3) {
         if (var1.contains(var11)) {
            return true;
         }
      }

      return false;
   }

   private static Object gunIndex(Object var0) {
      try {
         Class var1 = Class.forName("com.tacz.guns.api.TimelessAPI");

         for (Method var5 : var1.getMethods()) {
            if (var5.getName().equals("getCommonGunIndex") && var5.getParameterCount() == 1 && var5.getParameterTypes()[0].isInstance(var0)) {
               Object var6 = var5.invoke(null, var0);
               return var6 instanceof Optional ? ((Optional)var6).orElse(null) : var6;
            }
         }
      } catch (Throwable var7) {
         once("tacz_api", "TaCZ gun type lookup unavailable: " + var7.getClass().getSimpleName());
      }

      return null;
   }

   private static boolean explosive(Object var0) {
      String var1 = call(var0, new String[]{"getGunId"}) + " " + call(var0, new String[]{"getAmmoId"});
      var1 = var1.toLowerCase(Locale.ROOT);

      for (String var5 : new String[]{"rpg", "rocket", "grenade", "launcher", "missile", "40mm"}) {
         if (var1.contains(var5)) {
            return true;
         }
      }

      for (Class var8 = var0.getClass(); var8 != null; var8 = var8.getSuperclass()) {
         try {
            Field var9 = var8.getDeclaredField("explosion");
            if (var9.trySetAccessible() && var9.getType() == boolean.class) {
               return var9.getBoolean(var0);
            }
         } catch (ReflectiveOperationException | RuntimeException var6) {
         }
      }

      return false;
   }

   private static Object call(Object var0, String[] var1, Object... var2) {
      if (var0 == null) {
         return null;
      }

      for (String var6 : var1) {
         for (Method var10 : var0.getClass().getMethods()) {
            if (var10.getName().equals(var6) && var10.getParameterCount() == var2.length) {
               Class[] var11 = var10.getParameterTypes();
               boolean var12 = true;

               for (int var13 = 0; var13 < var2.length; var13++) {
                  if (var2[var13] != null) {
                     Class var14 = var11[var13];
                     if (var14.isPrimitive()) {
                        var14 = primitiveWrapper(var14);
                     }

                     if (!var14.isInstance(var2[var13])) {
                        var12 = false;
                        break;
                     }
                  }
               }

               if (var12) {
                  try {
                     return var10.invoke(var0, var2);
                  } catch (ReflectiveOperationException | IllegalArgumentException var15) {
                  }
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
      } else if (var0 == double.class) {
         return Double.class;
      } else if (var0 == byte.class) {
         return Byte.class;
      } else if (var0 == short.class) {
         return Short.class;
      } else {
         return var0 == char.class ? Character.class : var0;
      }
   }

   private static void once(String var0, String var1) {
      synchronized (DIAGNOSTICS) {
         if (DIAGNOSTICS.add(var0) && DIAGNOSTICS.size() <= 12) {
            System.err.println("[PersistentBallistics][IronBreaching] " + var1);
         }
      }
   }
}
