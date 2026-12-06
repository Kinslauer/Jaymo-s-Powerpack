package vn.persistentballistics;

import java.util.Arrays;
import java.util.Locale;

public final class PowerClassifier {
   private PowerClassifier() {
   }

   private static boolean has(String var0, String var1) {
      return var0.contains(var1);
   }

   public static boolean isHighPower(String var0, String var1) {
      if (var0 != null && !var0.isEmpty()) {
         String var2 = var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
         return has(var2, "357mag")
            || has(var2, "357sig")
            || has(var2, "44mag")
            || has(var2, "50ae")
            || has(var2, "500mag")
            || has(var2, "500sw")
            || has(var2, "454casull")
            || has(var2, "460sw")
            || has(var2, "480ruger")
            || has(var2, "10mmauto")
            || has(var2, "50actionexpress")
            || has(var2, "44remmag");
      } else {
         return false;
      }
   }

   public static AmmoClassifier.Group[] configGroups() {
      AmmoClassifier.Group[] var0 = AmmoClassifier.Group.values();
      return Arrays.copyOf(var0, var0.length - 1);
   }

   public static AmmoClassifier.Group overrideGroup(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
         if (var1.equals("pistolhigh")
            || var1.equals("highpowerpistol")
            || var1.equals("highpistol")
            || var1.equals("magnumhandgun")
            || var1.equals("pistolmagnum")) {
            return AmmoClassifier.Group.PISTOL_HIGH;
         } else {
            return !var1.equals("pistollow") && !var1.equals("lowpowerpistol") && !var1.equals("lowpistol") ? null : AmmoClassifier.Group.PISTOL;
         }
      }
   }
}
