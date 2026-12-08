package vn.persistentballistics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

public final class ExplosiveAmmoBypass {
   private static final ConcurrentHashMap<String, Boolean> ID_CACHE = new ConcurrentHashMap<>();
   private static volatile Class<?> cachedType;
   private static volatile Field cachedExplosion;
   private static volatile Method cachedAmmoId;
   private static volatile Method cachedGunId;

   private ExplosiveAmmoBypass() {
   }

   public static boolean shouldBypass(Object var0) {
      if (var0 == null) {
         return false;
      }

      Class var1 = var0.getClass();
      if (cachedType != var1) {
         synchronized (ExplosiveAmmoBypass.class) {
            if (cachedType != var1) {
               Field var3 = null;

               for (Class var4 = var1; var4 != null && var3 == null; var4 = var4.getSuperclass()) {
                  try {
                     var3 = var4.getDeclaredField("explosion");
                     var3.setAccessible(true);
                  } catch (ReflectiveOperationException | RuntimeException var12) {
                     var3 = null;
                  }
               }

               Method var5 = null;
               Method var6 = null;

               try {
                  var5 = var1.getMethod("getAmmoId");
               } catch (ReflectiveOperationException | RuntimeException var11) {
               }

               try {
                  var6 = var1.getMethod("getGunId");
               } catch (ReflectiveOperationException | RuntimeException var10) {
               }

               cachedExplosion = var3;
               cachedAmmoId = var5;
               cachedGunId = var6;
               cachedType = var1;
            }
         }
      }

      Field var14 = cachedExplosion;
      if (var14 != null) {
         try {
            if (var14.getBoolean(var0)) {
               return true;
            }
         } catch (ReflectiveOperationException | RuntimeException var9) {
         }
      }

      return isExplosiveId(readId(cachedAmmoId, var0)) ? true : isExplosiveId(readId(cachedGunId, var0));
   }

   private static String readId(Method var0, Object var1) {
      if (var0 == null) {
         return "";
      }

      try {
         Object var2 = var0.invoke(var1);
         return var2 == null ? "" : var2.toString();
      } catch (ReflectiveOperationException | RuntimeException var3) {
         return "";
      }
   }

   private static boolean isExplosiveId(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         Boolean var1 = ID_CACHE.get(var0);
         if (var1 != null) {
            return var1;
         }

         String var2 = var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
         boolean var3 = var2.contains("rpg")
            || var2.contains("rocket")
            || var2.contains("missile")
            || var2.contains("bazooka")
            || var2.contains("panzerfaust")
            || var2.contains("carlgustav")
            || var2.contains("javelin")
            || var2.contains("atgm")
            || var2.contains("nlaw")
            || var2.contains("m72law")
            || var2.contains("m136at4")
            || var2.contains("m202flash")
            || var2.contains("grenadelauncher")
            || var2.contains("m203grenade")
            || var2.contains("m320grenade")
            || var2.contains("m79grenade")
            || var2.contains("m32mgl");
         if (ID_CACHE.size() > 2048) {
            ID_CACHE.clear();
         }

         ID_CACHE.putIfAbsent(var0, var3);
         return var3;
      } else {
         return false;
      }
   }
}
