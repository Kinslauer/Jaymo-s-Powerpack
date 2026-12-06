package vn.taczdof.limb;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

public final class RecoilConditionRev173 {
   private static final Map<Object, Float> values = Collections.synchronizedMap(new WeakHashMap<>());

   public static double scale(Object var0, double var1) {
      Float var3 = values.get(var0);
      return var3 != null && Double.isFinite(var1) ? var1 * var3.floatValue() : var1;
   }

   static float factor(float var0) {
      return 1.0F + 0.35F * ConditionMathRev172.severity(var0);
   }

   static void register(AttachmentCacheProperty var0, float var1) {
      try {
         Object var2 = var0.getCache(GunProperties.RECOIL);
         if (var2 == null) {
            return;
         }

         float var3 = factor(var1);

         for (String var7 : new String[]{"left", "right"}) {
            Object var8 = var2.getClass().getMethod(var7).invoke(var2);
            if (var8 != null) {
               if (var3 == 1.0F) {
                  values.remove(var8);
               } else {
                  values.put(var8, var3);
               }
            }
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var9) {
      }
   }
}
