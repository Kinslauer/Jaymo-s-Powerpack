package vn.taczdof;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Properties;

public final class LauncherFilter {
   private static final Properties OVERRIDES = new Properties();

   private static String norm(String var0) {
      return var0 == null ? "" : var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   private static boolean rocket(String var0) {
      return var0.matches(".*(?:^|_)(?:rpg[0-9]*|rocket[s]?[0-9]*|missile[s]?|bazooka|panzerfaust|panzerschreck|recoilless|atgm|law|javelin|stinger)(?:_|$).*")
         || var0.matches(".*(?:^|_)(?:at4|m72|m136|carl_gustaf|matador|smaw|nlauncher)(?:_|$).*");
   }

   private static boolean grenade(String var0) {
      return var0.matches(".*(?:^|_)(?:grenade[s]?|40mm|40x46|40x53|m203|m320|m79|mk19|mgl|gp25|gp30)(?:_|$).*");
   }

   public static boolean classify(String var0, String var1, String var2) {
      String var3 = norm(var0);
      String var4 = norm(path(var1));
      String var5 = norm(path(var2));
      if (rocket(var5)) {
         return true;
      } else {
         return grenade(var5) || grenade(var3) ? false : rocket(var3) || rocket(var4);
      }
   }

   private static String path(String var0) {
      if (var0 == null) {
         return "";
      }

      int var1 = var0.indexOf(58);
      return var1 < 0 ? var0 : var0.substring(var1 + 1);
   }

   public static boolean excludes(String var0, String var1, String var2) {
      for (String var6 : new String[]{var1, var2}) {
         if (var6 != null) {
            String var7 = OVERRIDES.getProperty(var6);
            if ("true".equalsIgnoreCase(var7)) {
               return true;
            }

            if ("false".equalsIgnoreCase(var7)) {
               return false;
            }
         }
      }

      return classify(var0, var1, var2);
   }

   static {
      Path var0 = Paths.get("config", "taczoverhaul-casing-exclusions.properties");

      try {
         if (Files.isRegularFile(var0)) {
            for (String var2 : Files.readAllLines(var0)) {
               var2 = var2.trim();
               if (!var2.isEmpty() && !var2.startsWith("#")) {
                  int var3 = var2.indexOf(61);
                  if (var3 > 0) {
                     OVERRIDES.setProperty(var2.substring(0, var3).trim(), var2.substring(var3 + 1).trim());
                  }
               }
            }
         } else {
            Files.createDirectories(var0.getParent());
            Files.writeString(
               var0,
               "# Gun or ammo registry ID = true (hide casing), false (show casing)\n# tacz:rpg7=true\n# pack:custom_launcher=true\n# pack:grenade_launcher=false\n",
               StandardOpenOption.CREATE_NEW
            );
         }
      } catch (IOException | SecurityException var4) {
         System.err.println("[TaCZ Overhaul] casing exclusions: " + var4);
      }
   }
}
