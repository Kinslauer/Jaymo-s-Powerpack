package vn.persistentballistics;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class ImpactSettings {
   public static final boolean PENETRATION;
   public static final boolean SOUND;
   public static final boolean PARTICLES;

   private ImpactSettings() {
   }

   static {
      Properties var0 = new Properties();

      try {
         Path var1 = FabricLoader.getInstance().getConfigDir().resolve("taczoverhaul-impact.properties");
         if (Files.isRegularFile(var1)) {
            try (InputStream var2 = Files.newInputStream(var1)) {
               var0.load(var2);
            }
         } else {
            var0.setProperty("materialPassThrough", "true");
            var0.setProperty("impactSound", "true");
            var0.setProperty("impactParticles", "true");

            try (OutputStream var10 = Files.newOutputStream(var1, StandardOpenOption.CREATE_NEW)) {
               var0.store(var10, "TaCZ Overhaul - Minecraft gameplay and impact FX; restart to apply");
            }
         }
      } catch (Exception var9) {
         System.err.println("[PersistentBallistics] Impact settings: " + var9);
      }

      PENETRATION = Boolean.parseBoolean(var0.getProperty("materialPassThrough", "true"));
      SOUND = Boolean.parseBoolean(var0.getProperty("impactSound", "true"));
      PARTICLES = Boolean.parseBoolean(var0.getProperty("impactParticles", "true"));
   }
}
