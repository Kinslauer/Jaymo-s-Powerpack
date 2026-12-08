package vn.persistentballistics;

import java.util.Locale;

public final class AmmoClassifier {
   private AmmoClassifier() {
   }

   private static String n(String var0) {
      return var0 == null ? "" : var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
   }

   private static boolean any(String var0, String... var1) {
      for (String var5 : var1) {
         if (var0.contains(var5)) {
            return true;
         }
      }

      return false;
   }

   public static AmmoClassifier.Group overrideOriginal(String var0) {
      if (var0 == null) {
         return null;
      }

      return switch (n(var0)) {
         case "pistol", "smg", "handgun", "pistolsmg" -> AmmoClassifier.Group.PISTOL;
         case "rifle", "intermediate", "assaultrifle", "carbine" -> AmmoClassifier.Group.INTERMEDIATE;
         case "fullpower", "fullpowerrifle", "sniper", "dmr", "battlerifle" -> AmmoClassifier.Group.FULL_POWER;
         case "magnum", "magnumrifle" -> AmmoClassifier.Group.MAGNUM_RIFLE;
         case "heavy", "antimateriel", "antimaterial", "hcal", "50cal" -> AmmoClassifier.Group.ANTI_MATERIEL;
         case "shotgun", "buckshot", "pellet" -> AmmoClassifier.Group.SHOTGUN_PELLET;
         case "shotgunslug", "slug" -> AmmoClassifier.Group.SHOTGUN_SLUG;
         case "explosive", "rocket", "grenade" -> AmmoClassifier.Group.EXPLOSIVE;
         default -> null;
      };
   }

   public static AmmoClassifier.Group resolveOriginal(String var0, String var1, double var2) {
      AmmoClassifier.Group var4 = override(BallisticConfig.INSTANCE.overrides.get(var0));
      if (var4 != null) {
         return var4;
      }

      String var5 = n(var0);
      String var6 = n(var1);
      if (any(var5, "rpg", "rocket", "missile", "atgm", "grenade", "mortar", "heprojectile", "40mm", "20mmhe", "23mmhe", "30mmhe")) {
         return AmmoClassifier.Group.EXPLOSIVE;
      }

      if (any(var5, "50bmg", "127x99", "127x108", "145x114", "145mm", "127mm", "20x", "23x", "30x", "50cal", "50browning", "50mg", "ntw20", "14point5")) {
         return AmmoClassifier.Group.ANTI_MATERIEL;
      }

      if (any(var5, "300winmag", "300wm", "338", "338lapua", "338lm", "338norma", "375cheytac", "408cheytac", "416barrett", "magnumrifle")) {
         return AmmoClassifier.Group.MAGNUM_RIFLE;
      }

      if (any(var5, "slug12g", "12gslug", "12gaslug", "12gaugeslug", "20gslug", "shotgunslug", "sluground", "23x75slug", "slugshell")) {
         return AmmoClassifier.Group.SHOTGUN_SLUG;
      }

      if (any(var5, "12g", "12ga", "12gauge", "20gauge", "20ga", "410bore", "buckshot", "birdshot", "shotshell", "shotgun", "23x75", "pellet")) {
         return AmmoClassifier.Group.SHOTGUN_PELLET;
      }

      if (any(
         var5,
         "762x54",
         "76254r",
         "762x51",
         "762nato",
         "308win",
         "308",
         "3006",
         "3006springfield",
         "792x57",
         "8x57",
         "303british",
         "765x53",
         "77x58",
         "65creedmoor",
         "65x55",
         "68x51",
         "277fury",
         "4570",
         "fullpower"
      )) {
         return AmmoClassifier.Group.FULL_POWER;
      }

      if (any(
         var5,
         "556x45",
         "556",
         "223rem",
         "545x39",
         "545",
         "762x39",
         "76239",
         "300blk",
         "300aac",
         "68spc",
         "68x43",
         "65grendel",
         "65x39",
         "58x42",
         "6x43",
         "762x35",
         "intermediate",
         "cartridgeak"
      )) {
         return AmmoClassifier.Group.INTERMEDIATE;
      }

      if (any(
         var5,
         "9mm",
         "9x19",
         "9x18",
         "9x21",
         "45acp",
         "40sw",
         "10mmauto",
         "10mm",
         "380acp",
         "32acp",
         "25acp",
         "22lr",
         "22wmr",
         "22long",
         "357mag",
         "44mag",
         "38special",
         "50ae",
         "500mag",
         "762x25",
         "57x28",
         "46x30",
         "pistol",
         "revolver",
         "handgun",
         "smgammo"
      )) {
         return AmmoClassifier.Group.PISTOL;
      }

      if (any(var6, "rpg", "at4", "grenadelauncher", "rocketlauncher", "m79", "m320")) {
         return AmmoClassifier.Group.EXPLOSIVE;
      }

      if (any(var6, "m82", "m107", "barrett", "m95", "m99", "ntw", "ptrs", "amr", "antimateriel")) {
         return AmmoClassifier.Group.ANTI_MATERIEL;
      }

      if (any(var6, "awp", "awm", "338", "cheytac", "m200", "intervention")) {
         return AmmoClassifier.Group.MAGNUM_RIFLE;
      }

      if (any(var6, "shotgun", "m870", "m1014", "saiga12", "ksg", "spas12", "remington870")) {
         return AmmoClassifier.Group.SHOTGUN_PELLET;
      }

      if (any(var6, "mosin", "kar98", "m24", "m700", "svd", "dragunov", "fal", "g3", "m14", "scarh", "battlerifle", "sniper", "dmr")) {
         return AmmoClassifier.Group.FULL_POWER;
      }

      if (any(var6, "pistol", "glock", "m1911", "deagle", "revolver", "usp", "p226", "p320", "fiveseven", "mp5", "vector", "uzi", "pp19", "p90", "smg")) {
         return AmmoClassifier.Group.PISTOL;
      }

      if (any(var6, "assault", "carbine", "m4", "m16", "ak47", "ak74", "akm", "scar", "ar15", "hk416", "aug", "qbz", "rpk", "m249", "machinegun")) {
         return AmmoClassifier.Group.INTERMEDIATE;
      }

      if (!Double.isFinite(var2)) {
         var2 = 9.0;
      }

      if (var2 >= 32.0) {
         return AmmoClassifier.Group.ANTI_MATERIEL;
      } else if (var2 >= 21.0) {
         return AmmoClassifier.Group.MAGNUM_RIFLE;
      } else if (var2 >= 13.0) {
         return AmmoClassifier.Group.FULL_POWER;
      } else {
         return var2 <= 7.0 ? AmmoClassifier.Group.PISTOL : AmmoClassifier.Group.INTERMEDIATE;
      }
   }

   public static float defaultMultiplierOriginal(AmmoClassifier.Group var0) {
      return switch (var0) {
         case PISTOL -> 0.45F;
         case INTERMEDIATE -> 0.7F;
         case FULL_POWER -> 0.9F;
         case MAGNUM_RIFLE -> 1.15F;
         case ANTI_MATERIEL -> 1.8F;
         case SHOTGUN_PELLET -> 0.2F;
         case SHOTGUN_SLUG -> 0.7F;
         case EXPLOSIVE -> 1.5F;
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static float multiplierOriginal(AmmoClassifier.Group var0) {
      return BallisticConfig.INSTANCE.multiplier(var0);
   }

   public static AmmoClassifier.Group override(String var0) {
      AmmoClassifier.Group var10000 = PowerClassifier.overrideGroup(var0);
      return var10000 != null ? var10000 : overrideOriginal(var0);
   }

   public static AmmoClassifier.Group resolve(String var0, String var1, double var2) {
      return !BallisticConfig.INSTANCE.overrides.containsKey(var0) && PowerClassifier.isHighPower(var0, var1)
         ? AmmoClassifier.Group.PISTOL_HIGH
         : resolveOriginal(var0, var1, var2);
   }

   public static float defaultMultiplier(AmmoClassifier.Group var0) {
      return var0 == AmmoClassifier.Group.PISTOL_HIGH ? 0.56F : defaultMultiplierOriginal(var0);
   }

   public static float multiplier(AmmoClassifier.Group var0) {
      return var0 == AmmoClassifier.Group.PISTOL_HIGH
         ? BallisticConfig.INSTANCE.multiplier(AmmoClassifier.Group.INTERMEDIATE) * 0.8F
         : multiplierOriginal(var0);
   }

   public enum Group {
      PISTOL,
      INTERMEDIATE,
      FULL_POWER,
      MAGNUM_RIFLE,
      ANTI_MATERIEL,
      SHOTGUN_PELLET,
      SHOTGUN_SLUG,
      EXPLOSIVE,
      PISTOL_HIGH;
   }
}
