package vn.persistentballistics;

import java.util.Properties;

public final class SoilConfig116 {
   public static boolean migrate(Properties var0) {
      if ("true".equals(var0.getProperty("overhaul.soil450Applied"))) {
         return false;
      }

      var0.setProperty("hp.dirt", "450");
      var0.setProperty("material.soil.hp", "450");
      var0.setProperty("overhaul.soil150Applied", "true");
      var0.setProperty("overhaul.soil450Applied", "true");
      return true;
   }
}
