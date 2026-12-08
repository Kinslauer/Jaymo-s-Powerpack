package vn.taczdof;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class CasingOptions {
   private static volatile boolean value = true;
   private static boolean loaded;

   private static Path path() {
      return FabricLoader.getInstance().getConfigDir().resolve("taczoverhaul-casings.properties");
   }

   public static synchronized boolean enabled() {
      if (!loaded) {
         loaded = true;

         try {
            Properties var0 = new Properties();
            if (Files.isRegularFile(path())) {
               try (InputStream var1 = Files.newInputStream(path())) {
                  var0.load(var1);
               }
            }

            value = Boolean.parseBoolean(var0.getProperty("enabled", "true"));
         } catch (Exception var6) {
            System.err.println("[TaCZ Overhaul] casing config: " + var6);
         }
      }

      return value;
   }

   public static synchronized void setEnabled(boolean var0) {
      enabled();
      value = var0;

      try {
         Path var1 = path();
         Files.createDirectories(var1.getParent());
         Properties var2 = new Properties();
         var2.setProperty("enabled", Boolean.toString(var0));

         try (OutputStream var3 = Files.newOutputStream(var1)) {
            var2.store(var3, "Ground bullet casings");
         }
      } catch (Exception var8) {
         System.err.println("[TaCZ Overhaul] casing config save: " + var8);
      }
   }
}
