package taczoverhaul;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class PersistentToggle {
   private static boolean loaded;
   private static volatile boolean enabled = true;

   private PersistentToggle() {
   }

   private static Path configFile() {
      return FabricLoader.getInstance().getConfigDir().resolve("taczoverhaul-ballistics.properties");
   }

   public static synchronized boolean enabled() {
      if (!loaded) {
         loaded = true;

         try {
            Path var0 = configFile();
            if (Files.isRegularFile(var0)) {
               Properties var1 = new Properties();

               try (InputStream var2 = Files.newInputStream(var0)) {
                  var1.load(var2);
               }

               enabled = Boolean.parseBoolean(var1.getProperty("persistentBlockDamage", "true"));
            }
         } catch (Exception var7) {
            System.err.println("[TaCZ Overhaul] Could not load persistent damage setting: " + var7);
         }
      }

      return enabled;
   }

   public static synchronized void setEnabled(boolean var0) {
      enabled();
      enabled = var0;

      try {
         Path var1 = configFile();
         Files.createDirectories(var1.getParent());
         Properties var2 = new Properties();
         var2.setProperty("persistentBlockDamage", Boolean.toString(var0));

         try (OutputStream var3 = Files.newOutputStream(var1)) {
            var2.store(var3, "TaCZ Overhaul - Toggle persistent block damage (server-side gameplay setting)");
         }
      } catch (Exception var8) {
         System.err.println("[TaCZ Overhaul] Could not save persistent damage setting: " + var8);
      }
   }
}
