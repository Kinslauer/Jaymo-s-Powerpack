package vn.taczdof;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class HeavyRangeRev86 {
   private static final Set<String> TYPES = Set.of(
      "rpg", "heavy_weapon", "heavy_weapons", "heavyweapon", "heavyweapons", "launcher", "grenade_launcher", "rocket_launcher"
   );

   private HeavyRangeRev86() {
   }

   private static Object call(Object var0, String var1) throws ReflectiveOperationException {
      return var0.getClass().getMethod(var1).invoke(var0);
   }

   private static Field field(Object var0, String var1) throws ReflectiveOperationException {
      for (Class var2 = var0.getClass(); var2 != null; var2 = var2.getSuperclass()) {
         try {
            Field var3 = var2.getDeclaredField(var1);
            var3.setAccessible(true);
            return var3;
         } catch (NoSuchFieldException var4) {
         }
      }

      throw new NoSuchFieldException(var1);
   }

   public static void apply(Object var0) {
      if (var0 != null) {
         try {
            String var1 = String.valueOf(call(var0, "getType")).toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
            if (!TYPES.contains(var1)) {
               return;
            }

            Object var2 = call(var0, "getBulletData");
            if (var2 == null) {
               return;
            }

            Field var3 = field(var2, "gravity");
            float var4 = var3.getFloat(var2);
            if (!Float.isFinite(var4) || var4 < 0.12F) {
               var3.setFloat(var2, 0.12F);
            }

            fixRange(var2);
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var5) {
            GameBalanceRev7.log("heavy-range86-error", "[REV86] Heavy class data compatibility: " + var5);
         }
      }
   }

   private static void fixRange(Object var0) throws ReflectiveOperationException {
      Field var1 = field(var0, "extraDamage");
      Object var2 = var1.get(var0);
      if (var2 == null) {
         var2 = var1.getType().getConstructor().newInstance();
      }

      Field var3 = field(var2, "damageAdjust");
      List var5 = var3.get(var2) instanceof List var6 ? var6 : Collections.emptyList();
      float var10;
      if (var5.isEmpty()) {
         var10 = ((Number)call(var0, "getDamageAmount")).floatValue();
      } else {
         if (var5.size() != 1) {
            return;
         }

         Object var7 = var5.get(0);
         float var8 = ((Number)call(var7, "getDistance")).floatValue();
         if (Float.isFinite(var8) && var8 < 1024.0F) {
            return;
         }

         var10 = ((Number)call(var7, "getDamage")).floatValue();
      }

      if (Float.isFinite(var10)) {
         Class var11 = Class.forName(var2.getClass().getName() + "$DistanceDamagePair", true, var2.getClass().getClassLoader());
         Constructor var12 = var11.getConstructor(float.class, float.class);
         LinkedList var9 = new LinkedList();
         var9.add(var12.newInstance(64.0F, var10));
         var9.add(var12.newInstance(2.1474836E9F, var10));
         var3.set(var2, var9);
         var1.set(var0, var2);
      }
   }
}
