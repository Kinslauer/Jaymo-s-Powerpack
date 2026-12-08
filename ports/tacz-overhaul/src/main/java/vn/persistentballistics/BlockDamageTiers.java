package vn.persistentballistics;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.resource.index.CommonGunIndex;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Optional;
import java.util.Properties;
import net.minecraft.resources.Identifier;

public final class BlockDamageTiers {
   private static final String[] KEYS = new String[]{"pistol", "heavyPistol", "intermediate", "battleRifle", "sniper", "antiMaterial"};
   private static final double[] DEFAULTS = new double[]{1.0, 1.25, 1.5, 1.8, 2.0, 3.0};
   private static volatile double[] multipliers = (double[])DEFAULTS.clone();
   private static volatile boolean antiBreakTargets = true;

   private BlockDamageTiers() {
   }

   public static void load(Path var0) {
      Path var1 = var0.resolve("taczoverhaul-block-tiers.properties");
      Properties var2 = new Properties();

      try {
         if (Files.exists(var1)) {
            try (InputStream var3 = Files.newInputStream(var1)) {
               var2.load(var3);
            }
         } else {
            Files.createDirectories(var0);

            for (int var13 = 0; var13 < KEYS.length; var13++) {
               var2.setProperty(KEYS[var13], Double.toString(DEFAULTS[var13]));
            }

            var2.setProperty("antiMaterialBreakTargets", "true");

            try (OutputStream var14 = Files.newOutputStream(var1, StandardOpenOption.CREATE_NEW)) {
               var2.store(
                  var14,
                  "TaCZ Overhaul Minecraft block HP tiers; reload by restarting game. Break targets: one hit soft/planks, two to three hits soil and ordinary hard blocks."
               );
            }
         }
      } catch (IOException | IllegalArgumentException var12) {
         System.err.println("[TaCZ Overhaul] Block tier config: " + var12);
      }

      double[] var15 = (double[])DEFAULTS.clone();

      for (int var4 = 0; var4 < KEYS.length; var4++) {
         try {
            double var5 = Double.parseDouble(var2.getProperty(KEYS[var4], Double.toString(DEFAULTS[var4])));
            if (Double.isFinite(var5) && var5 >= 0.01 && var5 <= 100.0) {
               var15[var4] = var5;
            }
         } catch (NumberFormatException var7) {
         }
      }

      multipliers = var15;
      antiBreakTargets = Boolean.parseBoolean(var2.getProperty("antiMaterialBreakTargets", "true"));
      System.out.println("[TaCZ Overhaul] Block damage tiers: " + Arrays.toString(var15) + " break targets=" + antiBreakTargets);
   }

   public static int tier(AmmoClassifier.Group var0, String var1) {
      if (var0 == null) {
         return -1;
      } else if (var0 == AmmoClassifier.Group.SHOTGUN_PELLET || var0 == AmmoClassifier.Group.SHOTGUN_SLUG || var0 == AmmoClassifier.Group.EXPLOSIVE) {
         return -1;
      } else if (var0 == AmmoClassifier.Group.ANTI_MATERIEL) {
         return 5;
      } else if (var0 == AmmoClassifier.Group.PISTOL_HIGH) {
         return 1;
      } else if (var0 == AmmoClassifier.Group.PISTOL) {
         return 0;
      } else if ("sniper".equalsIgnoreCase(var1) || var0 == AmmoClassifier.Group.MAGNUM_RIFLE) {
         return 4;
      } else {
         return var0 == AmmoClassifier.Group.FULL_POWER ? 3 : 2;
      }
   }

   private static boolean soft(BlockMaterial var0) {
      return var0 == BlockMaterial.FRAGILE || var0 == BlockMaterial.FOLIAGE || var0 == BlockMaterial.SOFT || var0 == BlockMaterial.WOOD_THIN;
   }

   private static boolean hard(BlockMaterial var0) {
      return var0 == BlockMaterial.SOIL
         || var0 == BlockMaterial.WOOD_SOLID
         || var0 == BlockMaterial.SOFT_STONE
         || var0 == BlockMaterial.MASONRY
         || var0 == BlockMaterial.STONE
         || var0 == BlockMaterial.DENSE_STONE
         || var0 == BlockMaterial.CONCRETE
         || var0 == BlockMaterial.METAL_THIN
         || var0 == BlockMaterial.METAL;
   }

   public static int calculate(float var0, int var1, BlockMaterial var2, int var3) {
      if (Float.isFinite(var0) && !(var0 <= 0.0F) && var3 > 0 && var1 >= 0 && var1 < KEYS.length) {
         double var4 = var0 * multipliers[var1];
         int var6 = (int)Math.max(1L, Math.min(var3, Math.round(var4)));
         if (var1 == 5 && antiBreakTargets) {
            if (soft(var2)) {
               return var3;
            }

            if (hard(var2)) {
               return Math.max((int)((var3 + 2L) / 3L), Math.min((int)((var3 + 1L) / 2L), var6));
            }
         }

         return var6;
      } else {
         return 0;
      }
   }

   public static int hitDamage(float var0, double var1, AmmoClassifier.Group var3, BlockMaterial var4, int var5, Identifier var6) {
      String var7 = "";
      if (var6 != null && (var3 == AmmoClassifier.Group.INTERMEDIATE || var3 == AmmoClassifier.Group.FULL_POWER)) {
         Optional var8 = TimelessAPI.getCommonGunIndex(var6);
         if (var8.isPresent()) {
            var7 = ((CommonGunIndex)var8.get()).getType();
         }
      }

      int var9 = tier(var3, var7);
      return var9 < 0 ? PlankBallisticsFix.hitDamage(var0, var1, var3, var4) : calculate(var0, var9, var4, var5);
   }
}
