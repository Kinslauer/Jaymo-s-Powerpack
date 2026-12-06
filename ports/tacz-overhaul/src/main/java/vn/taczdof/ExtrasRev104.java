package vn.taczdof;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * The Extra switches, kept in config/tacz-overhaul-extras.properties. Of the original six, three are still used: the
 * magazine system (read once at start-up, so a change needs a restart), TaCZ's own crosshair (shown, as the pack had it)
 * and stronger recoil (off, so it doesn't stack on the pack's tuned recoil). Advanced health, stamina and voxel gore aren't
 * ported (the pack has Wounds and its own stamina); their keys stay in the file so old files still line up.
 */
public final class ExtrasRev104 {
   private static final Path FILE = Path.of("config", "tacz-overhaul-extras.properties");
   private static final String[] KEYS = new String[]{
      "enableMagazineSystem", "enableAdvancedHealth", "enableTaczCrosshair", "enableStamina", "enableVoxelGore", "enableStrongerRecoil"
   };
   private static final boolean[] DEFAULT = new boolean[]{true, false, true, false, false, false};
   private static volatile int wanted = load();
   private static final int startup = wanted;

   private static int load() {
      Properties var0 = new Properties();

      try (InputStream var1 = Files.newInputStream(FILE)) {
         var0.load(var1);
      } catch (IOException var6) {
      }

      int var7 = 0;

      for (int var2 = 0; var2 < KEYS.length; var2++) {
         boolean var3 = Boolean.parseBoolean(var0.getProperty(KEYS[var2], Boolean.toString(DEFAULT[var2])));
         if (var3) {
            var7 |= 1 << var2;
         }
      }

      return var7;
   }

   public static boolean desired(int var0) {
      return (wanted & 1 << var0) != 0;
   }

   public static boolean magazine() {
      return (startup & 1) != 0;
   }

   public static boolean hideCrosshair() {
      return !desired(2);
   }

   public static boolean restart() {
      return ((startup ^ wanted) & 1) != 0;
   }

   public static boolean strongerRecoil() {
      return desired(5);
   }

   public static synchronized void toggle(int var0) {
      if (var0 >= 0 && var0 < KEYS.length) {
         int var1 = wanted ^ 1 << var0;
         StringBuilder var2 = new StringBuilder();

         for (int var3 = 0; var3 < KEYS.length; var3++) {
            var2.append(KEYS[var3]).append('=').append((var1 & 1 << var3) != 0).append('\n');
         }

         try {
            Files.createDirectories(FILE.getParent());
            Path var7 = FILE.resolveSibling(FILE.getFileName().toString() + ".tmp");
            Files.writeString(var7, var2.toString());

            try {
               Files.move(var7, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException var5) {
               Files.move(var7, FILE, StandardCopyOption.REPLACE_EXISTING);
            }

            wanted = var1;
         } catch (IOException var6) {
            System.err.println("[TaCZ Overhaul] Could not save Extra settings: " + var6);
         }
      }
   }
}
