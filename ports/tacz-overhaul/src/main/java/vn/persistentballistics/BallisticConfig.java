package vn.persistentballistics;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

public final class BallisticConfig {
   public static final BallisticConfig INSTANCE = new BallisticConfig();
   private static final int MIN_HP = 100;
   private static final int MAX_HP = 2000;
   public boolean blockDrops = false;
   public boolean showCracks = true;
   public boolean protectUnbreakable = true;
   public double damageScale = 0.75;
   public int planksHP = 550;
   public int logsHP = 780;
   public int stoneHP = 1320;
   public int concreteHP = 1720;
   public int dirtHP = 450;
   public int glassHP = 100;
   public int metalHP = 1950;
   public int obsidianHP = 2000;
   public int defaultHP = 930;
   public final Map<String, String> overrides = new HashMap<>();
   public final Map<String, Integer> blockHPOverrides = new HashMap<>();
   private final EnumMap<BlockMaterial, Integer> materialHP = new EnumMap<>(BlockMaterial.class);
   private final EnumMap<AmmoClassifier.Group, Float> ammoMultiplier = new EnumMap<>(AmmoClassifier.Group.class);

   public float multiplier(AmmoClassifier.Group var1) {
      return this.ammoMultiplier.getOrDefault(var1, AmmoClassifier.defaultMultiplier(var1));
   }

   public int hp(BlockMaterial var1, float var2) {
      return var1 == BlockMaterial.DEFAULT
         ? clampHP(Math.round((float)(BlockMaterial.hp(var1, var2) * this.defaultHP / 930.0)))
         : this.materialHP.getOrDefault(var1, BlockMaterial.hp(var1, var2));
   }

   private static int clampHP(int var0) {
      return Math.max(100, Math.min(2000, var0));
   }

   private static boolean b(Properties var0, String var1, boolean var2) {
      return Boolean.parseBoolean(var0.getProperty(var1, Boolean.toString(var2)));
   }

   private static double num(Properties var0, String var1, double var2) {
      try {
         return Double.parseDouble(var0.getProperty(var1));
      } catch (Exception var5) {
         return var2;
      }
   }

   private static int hp(Properties var0, String var1, int var2) {
      return clampHP((int)num(var0, var1, var2));
   }

   private static String materialKey(BlockMaterial var0) {
      return "material." + var0.name().toLowerCase(Locale.ROOT) + ".hp";
   }

   private static String multKey(AmmoClassifier.Group var0) {
      return "multiplier." + var0.name().toLowerCase(Locale.ROOT);
   }

   private static int oldHp(BlockMaterial var0) {
      return switch (var0) {
         case FRAGILE, FOLIAGE -> 10;
         case SOFT -> 18;
         case SOIL -> 26;
         case WOOD_THIN -> 40;
         case WOOD_SOLID -> 58;
         case SOFT_STONE -> 48;
         case MASONRY -> 72;
         case STONE -> 76;
         case DENSE_STONE -> 92;
         case CONCRETE -> 90;
         case METAL_THIN -> 70;
         case METAL, OBSIDIAN -> 100;
         case DEFAULT -> 55;
      };
   }

   private static void upgradeValue(Properties var0, String var1, int var2, int var3) {
      if (var0.containsKey(var1)) {
         try {
            int var4 = (int)Double.parseDouble(var0.getProperty(var1).trim());
            int var5 = var4 == var2 ? var3 : clampHP(Math.round((float)(var4 * var3) / var2));
            var0.setProperty(var1, Integer.toString(var5));
         } catch (Exception var6) {
            var0.remove(var1);
         }
      }
   }

   private static void migrateV11(Properties var0) {
      for (BlockMaterial var4 : BlockMaterial.values()) {
         upgradeValue(var0, materialKey(var4), oldHp(var4), var4.hp);
      }

      String[][] var8 = new String[][]{
         {"hp.planks", "40", "550"},
         {"hp.logs", "58", "780"},
         {"hp.stone", "76", "1320"},
         {"hp.concrete", "90", "1720"},
         {"hp.dirt", "26", "450"},
         {"hp.glass", "10", "100"},
         {"hp.metal", "100", "1950"},
         {"hp.obsidian", "100", "2000"},
         {"hp.default", "55", "930"}
      };

      for (String[] var5 : var8) {
         upgradeValue(var0, var5[0], Integer.parseInt(var5[1]), Integer.parseInt(var5[2]));
      }

      for (String var12 : new ArrayList<>(var0.stringPropertyNames())) {
         if (var12.startsWith("hpblock.")) {
            String var14 = var12.substring(8);
            int var15 = var14.indexOf(46);
            if (var15 > 0) {
               String var6 = var14.substring(0, var15) + ":" + var14.substring(var15 + 1);
               BlockMaterial var7 = BlockMaterial.classify(var6, false, false);
               upgradeValue(var0, var12, oldHp(var7), var7.hp);
            }
         }
      }
   }

   public void load(Path var1) {
      try {
         Path var2 = var1.resolve("persistent_ballistics.properties");
         Properties var3 = new Properties();
         boolean var4 = Files.isRegularFile(var2);
         if (var4) {
            try (InputStream var5 = Files.newInputStream(var2)) {
               var3.load(var5);
            }
         }

         String var20 = var3.getProperty("schemaVersion", "");
         boolean var6 = !"3".equals(var20);
         if (var6) {
            if (var4) {
               Path var7 = var2.resolveSibling(var2.getFileName() + ".v1_1_backup");
               if (!Files.exists(var7)) {
                  Files.copy(var2, var7);
               }
            }

            if ("2".equals(var20)) {
               migrateV11(var3);
            } else {
               String[][] var21 = new String[][]{
                  {"hp.planks", "130"},
                  {"hp.logs", "225"},
                  {"hp.stone", "285"},
                  {"hp.concrete", "360"},
                  {"hp.dirt", "75"},
                  {"hp.glass", "30"},
                  {"hp.metal", "900"},
                  {"hp.obsidian", "2400"},
                  {"hp.default", "150"}
               };

               for (String[] var11 : var21) {
                  if (var11[1].equals(var3.getProperty(var11[0]))) {
                     var3.remove(var11[0]);
                  }
               }

               if ("8.0".equals(var3.getProperty("damageScale"))) {
                  var3.remove("damageScale");
               }
            }

            var3.setProperty("schemaVersion", "3");
         }

         Properties var22 = new Properties();
         var22.setProperty("schemaVersion", "3");
         var22.setProperty("blockDrops", "false");
         var22.setProperty("showCracks", "true");
         var22.setProperty("protectUnbreakable", "true");
         var22.setProperty("damageScale", "0.75");

         for (BlockMaterial var40 : BlockMaterial.values()) {
            var22.setProperty(materialKey(var40), Integer.toString(var40.hp));
         }

         var22.setProperty("hp.planks", "550");
         var22.setProperty("hp.logs", "780");
         var22.setProperty("hp.stone", "1320");
         var22.setProperty("hp.concrete", "1720");
         var22.setProperty("hp.dirt", "450");
         var22.setProperty("hp.glass", "100");
         var22.setProperty("hp.metal", "1950");
         var22.setProperty("hp.obsidian", "2000");
         var22.setProperty("hp.default", "930");

         for (AmmoClassifier.Group var41 : PowerClassifier.configGroups()) {
            var22.setProperty(multKey(var41), Float.toString(AmmoClassifier.defaultMultiplier(var41)));
         }

         boolean var25 = var6;
         var25 |= SoilConfig116.migrate(var3);

         for (String var36 : var22.stringPropertyNames()) {
            if (!var3.containsKey(var36)) {
               var3.setProperty(var36, var22.getProperty(var36));
               var25 = true;
            }
         }

         if (var25) {
            Files.createDirectories(var1);

            try (OutputStream var30 = Files.newOutputStream(var2)) {
               var3.store(var30, "Persistent Ballistics v1.2: HP 100..2000; TaCZ damage × ammo multiplier × material resistance");
            }
         }

         this.blockDrops = b(var3, "blockDrops", false);
         this.showCracks = b(var3, "showCracks", true);
         this.protectUnbreakable = b(var3, "protectUnbreakable", true);
         this.damageScale = Math.max(0.05, Math.min(3.0, num(var3, "damageScale", 0.75)));
         this.planksHP = hp(var3, "hp.planks", 550);
         this.logsHP = hp(var3, "hp.logs", 780);
         this.stoneHP = hp(var3, "hp.stone", 1320);
         this.concreteHP = hp(var3, "hp.concrete", 1720);
         this.dirtHP = hp(var3, "hp.dirt", 450);
         this.glassHP = hp(var3, "hp.glass", 100);
         this.metalHP = hp(var3, "hp.metal", 1950);
         this.obsidianHP = hp(var3, "hp.obsidian", 2000);
         this.defaultHP = hp(var3, "hp.default", 930);
         this.materialHP.clear();

         for (BlockMaterial var12 : BlockMaterial.values()) {
            this.materialHP.put(var12, hp(var3, materialKey(var12), var12.hp));
         }

         if (this.planksHP != 550) {
            this.materialHP.put(BlockMaterial.WOOD_THIN, this.planksHP);
         }

         if (this.logsHP != 780) {
            this.materialHP.put(BlockMaterial.WOOD_SOLID, this.logsHP);
         }

         if (this.stoneHP != 1320) {
            this.materialHP.put(BlockMaterial.STONE, this.stoneHP);
         }

         if (this.concreteHP != 1720) {
            this.materialHP.put(BlockMaterial.CONCRETE, this.concreteHP);
         }

         if (this.dirtHP != 450) {
            this.materialHP.put(BlockMaterial.SOIL, this.dirtHP);
         }

         if (this.glassHP != 100) {
            this.materialHP.put(BlockMaterial.FRAGILE, this.glassHP);
         }

         if (this.metalHP != 1950) {
            this.materialHP.put(BlockMaterial.METAL, this.metalHP);
         }

         if (this.obsidianHP != 2000) {
            this.materialHP.put(BlockMaterial.OBSIDIAN, this.obsidianHP);
         }

         this.ammoMultiplier.clear();

         for (AmmoClassifier.Group var46 : PowerClassifier.configGroups()) {
            double var13 = num(var3, multKey(var46), AmmoClassifier.defaultMultiplier(var46));
            if (!Double.isFinite(var13)) {
               var13 = AmmoClassifier.defaultMultiplier(var46);
            }

            this.ammoMultiplier.put(var46, (float)Math.max(0.01, Math.min(5.0, var13)));
         }

         this.overrides.clear();
         this.blockHPOverrides.clear();

         for (String var39 : var3.stringPropertyNames()) {
            if (var39.startsWith("hpblock.")) {
               String var44 = var39.substring(8);
               int var47 = var44.indexOf(46);
               if (var47 > 0) {
                  this.blockHPOverrides.put(var44.substring(0, var47) + ":" + var44.substring(var47 + 1), hp(var3, var39, 930));
               }
            } else if (var39.startsWith("ammo.")) {
               String var45 = var39.substring(5);
               int var48 = var45.indexOf(46);
               if (var48 > 0) {
                  this.overrides.put(var45.substring(0, var48) + ":" + var45.substring(var48 + 1), var3.getProperty(var39).trim().toLowerCase(Locale.ROOT));
               }
            }
         }

         System.out.println("[PersistentBallistics] v1.2 config: HP 100..2000, TaCZ damageScale=" + this.damageScale + ", migrated=" + var6);
      } catch (Exception var19) {
         System.err.println("[PersistentBallistics] Cannot load configuration: " + var19);
      }
   }
}
