package vn.taczdof;

import java.util.Locale;

public final class ThermalScopeNames {
   private static final String[] SPECIAL = new String[]{
      "thermal",
      "therm",
      "infrared",
      "infra_red",
      "whitehot",
      "white_hot",
      "wht_hot",
      "blackhot",
      "black_hot",
      "nightvision",
      "night_vision",
      "night-vision",
      "nvg",
      "heat",
      "reap_ir",
      "reap-ir",
      "reapir",
      "scope_fmp13",
      "fmp13",
      "fmp_13",
      "pulsar_xl50",
      "pulsar-xl50",
      "pulsar",
      "xl50",
      "flir",
      "ir_scope",
      "scope_ir",
      "pvs14",
      "pvs_14"
   };

   private ThermalScopeNames() {
   }

   public static boolean isSpecial(String var0) {
      if (var0 != null && !var0.isBlank()) {
         String var1 = var0.toLowerCase(Locale.ROOT);

         for (String var5 : SPECIAL) {
            if (var1.contains(var5)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }
}
