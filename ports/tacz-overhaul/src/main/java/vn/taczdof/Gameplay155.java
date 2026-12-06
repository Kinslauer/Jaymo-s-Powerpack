package vn.taczdof;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class Gameplay155 {
   private static final Map<String, float[]> PROFILES = load();
   private static final Map<Object, Boolean> DONE = new WeakHashMap<>();

   private Gameplay155() {
   }

   public static double noRecovery(double var0, double var2) {
      if (!Double.isFinite(var2)) {
         return var0;
      } else if (Double.isFinite(var0) && var0 != 0.0) {
         return Math.signum(var0) == Math.signum(var2) && !(Math.abs(var2) < Math.abs(var0)) ? var2 : var0;
      } else {
         return var2;
      }
   }

   private static Map<String, float[]> load() {
      HashMap var0 = new HashMap();

      try (InputStream var1 = Gameplay155.class.getResourceAsStream("/assets/taczoverhaul/gameplay_profiles.tsv")) {
         if (var1 == null) {
            return var0;
         }

         String var3;
         try (BufferedReader var2 = new BufferedReader(new InputStreamReader(var1, StandardCharsets.UTF_8))) {
            while ((var3 = var2.readLine()) != null) {
               if (!var3.startsWith("#")) {
                  String[] var4 = var3.split("\\t");
                  if (var4.length == 3) {
                     var0.put(var4[0], new float[]{Float.parseFloat(var4[1]), Float.parseFloat(var4[2])});
                  }
               }
            }
         }
      } catch (Exception var9) {
         System.err.println("[TaCZ Overhaul] Could not load gameplay profiles: " + var9);
      }

      return var0;
   }

   private static Field field(Class<?> var0, String var1) throws ReflectiveOperationException {
      Field var2 = var0.getDeclaredField(var1);
      var2.setAccessible(true);
      return var2;
   }

   public static synchronized void tune(Object var0, Object var1) {
      if (var0 != null && var1 != null && !DONE.containsKey(var1)) {
         DONE.put(var1, Boolean.TRUE);

         try {
            Object var2 = var0.getClass().getMethod("getAmmoId").invoke(var0);
            if (var2 == null) {
               return;
            }

            float[] var3 = PROFILES.get(var2.toString());
            if (var3 == null) {
               return;
            }

            Class var4 = var1.getClass();
            if (var4.getMethod("getExplosionData").invoke(var1) != null) {
               return;
            }

            Field var5 = field(var4, "speed");
            float var6 = var5.getFloat(var1);
            if (!Float.isFinite(var6) || var6 <= 0.0F || !Float.isFinite(var3[0]) || var3[0] <= 0.0F) {
               return;
            }

            Object var7 = var4.getMethod("getExtraDamage").invoke(var1);
            Field var8 = var7 == null ? null : field(var7.getClass(), "armorIgnore");
            var5.setFloat(var1, var6 * 0.5F + var3[0] * 0.5F);
            if (var8 != null && Float.isFinite(var3[1])) {
               var8.setFloat(var7, Math.max(0.0F, Math.min(1.0F, var3[1])));
            }
         } catch (ReflectiveOperationException | RuntimeException var9) {
            System.err.println("[TaCZ Overhaul] Gameplay profile skipped: " + var9.getClass().getSimpleName());
         }
      }
   }
}
