package vn.taczdof.extras;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

public final class ExtraOptions {
   private static final Properties VALUES = new Properties();
   private static final Properties DEFAULTS = new Properties();
   private static volatile boolean active = false;
   private static final Path PATH = Paths.get("config", "taczoverhaul-extras.properties");

   public static boolean enabled(String var0) {
      return Boolean.parseBoolean(VALUES.getProperty(var0, "false"));
   }

   public static boolean active() {
      return active;
   }

   public static void setActive(boolean var0) {
      active = var0;
   }

   public static boolean isOption(String var0) {
      return DEFAULTS.containsKey(var0);
   }

   public static synchronized void toggle(String var0) {
      if (active && isOption(var0)) {
         VALUES.setProperty(var0, Boolean.toString(!enabled(var0)));
         save();
      }
   }

   public static synchronized void reset() {
      if (active) {
         for (String var1 : DEFAULTS.stringPropertyNames()) {
            VALUES.setProperty(var1, DEFAULTS.getProperty(var1));
         }

         save();
      }
   }

   private static void save() {
      try {
         Files.createDirectories(PATH.getParent());
         Path var0 = PATH.resolveSibling(PATH.getFileName() + ".tmp");

         try (OutputStream var1 = Files.newOutputStream(var0)) {
            VALUES.store(var1, "TaCZ Overhaul extras; match client/server settings for multiplayer.");
         }

         try {
            Files.move(var0, PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var5) {
            Files.move(var0, PATH, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException var7) {
         System.err.println("[TaCZ Overhaul] extras save: " + var7);
      }
   }

   static {
      for (String var3 : new String[]{
         "suppressHeadshotSounds",
         "suppressHitSounds",
         "suppressKillSounds",
         "hideHitMarkers",
         "forceFirstPersonShootingSound",
         "broadcastFirstPersonGunSounds",
         "manualBolting",
         "shootWhileSprinting",
         "reloadWhileSprinting",
         "cancelInspection",
         "reloadInterruptsShooting",
         "fireSelectInterruptsShooting"
      }) {
         VALUES.setProperty(var3, "true");
      }

      for (String var14 : new String[]{"forceDefaultHitAndKillSounds", "stopAimingWhileReloading", "stopAimingWhileBolting"}) {
         VALUES.setProperty(var14, "false");
      }

      DEFAULTS.putAll(VALUES);

      try {
         if (Files.isRegularFile(PATH)) {
            try (InputStream var10 = Files.newInputStream(PATH)) {
               VALUES.load(var10);
            }
         } else {
            Files.createDirectories(PATH.getParent());

            try (OutputStream var11 = Files.newOutputStream(PATH, StandardOpenOption.CREATE_NEW)) {
               VALUES.store(var11, "TaCZ Overhaul extras; restart game after editing; server and client must agree on handling.");
            }
         }
      } catch (IOException | IllegalArgumentException var8) {
         System.err.println("[TaCZ Overhaul] extras config: " + var8);
      }
   }
}
