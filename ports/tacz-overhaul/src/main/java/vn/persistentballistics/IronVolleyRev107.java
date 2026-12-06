package vn.persistentballistics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class IronVolleyRev107 {
   private static final ThreadLocal<IronVolleyRev107.Shot> ACTIVE = new ThreadLocal<>();
   private static final Map<Object, IronVolleyRev107.Shot> BULLETS = new WeakHashMap<>();
   private static final Map<Object, Map<IronVolleyRev107.Key, IronVolleyRev107.Shot>> FALLBACK = new WeakHashMap<>();

   public static void begin() {
      ACTIVE.set(new IronVolleyRev107.Shot());
   }

   public static void end() {
      ACTIVE.remove();
   }

   public static synchronized void attach(Object var0) {
      IronVolleyRev107.Shot var1 = ACTIVE.get();
      if (var1 != null) {
         BULLETS.put(var0, var1);
      }
   }

   private static Object call(Object var0, String... var1) {
      if (var0 == null) {
         return null;
      }

      for (String var5 : var1) {
         try {
            Method var6 = var0.getClass().getMethod(var5);
            return var6.invoke(var0);
         } catch (ReflectiveOperationException | RuntimeException var7) {
         }
      }

      return null;
   }

   private static Integer age(Object var0) {
      for (Class var1 = var0.getClass(); var1 != null; var1 = var1.getSuperclass()) {
         for (String var5 : new String[]{"tickCount", "tickCount"}) {
            try {
               Field var6 = var1.getDeclaredField(var5);
               var6.setAccessible(true);
               return var6.getInt(var0);
            } catch (ReflectiveOperationException | RuntimeException var7) {
            }
         }
      }

      return null;
   }

   private static IronVolleyRev107.Shot shot(Object var0, Object var1) {
      IronVolleyRev107.Shot var2 = BULLETS.get(var1);
      if (var2 != null) {
         return var2;
      }

      Object var3 = call(var1, "getOwner", "getOwner");
      Object var4 = call(var3, "getUUID", "getUUID");
      Object var5 = call(var1, "getGunId");
      Object var6 = call(var0, "getGameTime", "getGameTime");
      Integer var7 = age(var1);
      if (var4 != null && var5 != null && var6 instanceof Number && var7 != null) {
         long var8 = ((Number)var6).longValue();
         Map<IronVolleyRev107.Key, IronVolleyRev107.Shot> var10 = FALLBACK.computeIfAbsent(var0, var0x -> new HashMap<>());
         if (var10.size() > 128) {
            var10.keySet().removeIf(var2x -> var8 - var2x.born() > 1200L);
         }

         var2 = var10.computeIfAbsent(new IronVolleyRev107.Key(var4, var5.toString(), var8 - Math.max(0, var7)), var0x -> new IronVolleyRev107.Shot());
         BULLETS.put(var1, var2);
         return var2;
      } else {
         return null;
      }
   }

   public static synchronized void open(Object var0, Object var1, Object var2, Object var3) {
      if (var0 != null && var1 != null && var2 != null && var3 != null && !var3.toString().contains("open=true")) {
         IronVolleyRev107.Shot var4 = shot(var0, var2);
         if (var4 != null && !var4.used) {
            Object var5 = call(var1, "above", "above");
            boolean var6 = IronDoorStateCompat.openAt(var0, var1);
            if (var5 != null) {
               var6 = IronDoorStateCompat.openAt(var0, var5) || var6;
            }

            if (var6) {
               var4.used = true;
            }
         }
      }
   }

   private record Key(Object owner, String gun, long born) {
   }

   private static final class Shot {
      boolean used;
   }
}
