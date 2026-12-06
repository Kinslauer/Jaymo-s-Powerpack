package vn.taczdof;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

public final class AbsoluteSpeedRev12 {
   private static final Map<Object, Boolean> OVERRIDDEN = Collections.synchronizedMap(new WeakHashMap<>());

   private AbsoluteSpeedRev12() {
   }

   public static void mark(Object var0) {
      if (var0 != null) {
         OVERRIDDEN.put(var0, Boolean.TRUE);
      }
   }

   public static boolean hasOverride(Object var0) {
      return var0 != null && OVERRIDDEN.containsKey(var0);
   }

   public static float factorF(Double var0, Object var1) {
      return hasOverride(var1) ? 1.0F : Math.min(var0.floatValue(), 1.0F);
   }

   public static double factorD(Double var0, Object var1) {
      return hasOverride(var1) ? 1.0 : Math.min(var0, 1.0);
   }
}
