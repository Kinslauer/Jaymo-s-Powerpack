package vn.taczdof.mag;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.TimelessAPI;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.item.ItemDisplayContext;

public final class MagazineScale {
   static final float TILT_X = 0.3F;
   static final float TILT_Y = 1.05F;
   private static final ConcurrentHashMap<String, MagazineScale.Family> FAMILIES = new ConcurrentHashMap<>();

   static MagazineScale.Family family(String var0, String var1, String var2, boolean var3) {
      if (var3 || type38(var1)) {
         return MagazineScale.Family.CLIP;
      }

      if (FeedProfiles.cylinderId(var1)) {
         return MagazineScale.Family.CYLINDER;
      }

      String var4 = norm(var0);
      String var5 = norm(path(var1));
      String var6 = norm(path(var2));
      if (!var5.matches("(?:mk19|ags17|ags30|qlz87|qlz04|hkagm|ag36).*")
         && (!var4.equals("mg") && !var4.contains("machinegun") && !var4.contains("launcher") || !var6.equals("40mm") && !var6.equals("30mm"))) {
         if (var4.contains("pistol") || var4.contains("handgun") || var4.contains("revolver")) {
            return MagazineScale.Family.PISTOL;
         } else if (var4.contains("smg") || var4.contains("submachine") || var4.contains("pdw")) {
            return MagazineScale.Family.SMG;
         } else if (var4.contains("machinegun") || var4.equals("mg") || var4.equals("lmg")) {
            return MagazineScale.Family.LARGE;
         } else if (var4.contains("dmr") || var4.contains("sniper") || var4.contains("battle") || var4.contains("shotgun")) {
            return MagazineScale.Family.HEAVY;
         } else if (var4.contains("rifle")) {
            return heavy(var5, var6) ? MagazineScale.Family.HEAVY : MagazineScale.Family.RIFLE;
         } else if (var5.matches("(?:glock|m1911|1911|m9a|p320|p226|deagle|deserteagle|cz75|hk(mk23|usp)|b93r|tec9|p99).*")) {
            return MagazineScale.Family.PISTOL;
         } else if (var5.matches("(?:mp5|hkmp5|mp7|hkmp7|p90|ump|uzi|vector|pp19|mp9|mac10).*")) {
            return MagazineScale.Family.SMG;
         } else if (var5.matches("(?:m249|pkm|rpk|fnevolys|minigun|m240).*")) {
            return MagazineScale.Family.LARGE;
         } else {
            return heavy(var5, var6) ? MagazineScale.Family.HEAVY : MagazineScale.Family.RIFLE;
         }
      } else {
         return MagazineScale.Family.GRENADE_BOX;
      }
   }

   private static boolean heavy(String var0, String var1) {
      return var0.matches("(?:fnfal|fal|hkg3|g3|scarh|scarmk20|m14|mk14|sr25|svd|ar10|hcar).*")
         || var1.equals("762x51")
         || var1.equals("762x54r")
         || var1.equals("308")
         || var1.equals("308win");
   }

   private static String path(String var0) {
      return var0 == null ? "" : var0.substring(var0.indexOf(58) + 1);
   }

   private static String norm(String var0) {
      return var0 == null ? "" : var0.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
   }

   static void clearFamilies() {
      FAMILIES.clear();
   }

   static MagazineScale.Family family(MagData var0) {
      if (var0.isClip()) {
         return MagazineScale.Family.CLIP;
      }

      if (FeedProfiles.cylinder(var0.gun())) {
         return MagazineScale.Family.CYLINDER;
      }

      String var1 = var0.gun().toString();
      String var2 = var0.ammo() == null ? "" : var0.ammo().toString();
      MagazineScale.Family var3 = FAMILIES.get(var1);
      if (var3 != null) {
         return var3;
      }

      String var4 = "";

      try {
         var4 = TimelessAPI.getCommonGunIndex(var0.gun()).map(var0x -> var0x.getType()).orElse("");
      } catch (RuntimeException | LinkageError var6) {
      }

      MagazineScale.Family var5 = family(var4, var1, var2, false);
      if (!var4.isEmpty() && FAMILIES.size() < 4096) {
         FAMILIES.putIfAbsent(var1, var5);
      }

      return var5;
   }

   static float target(MagazineScale.Family var0, int var1) {
      int var2 = Math.max(1, Math.min(200, var1));

      return switch (var0) {
         case PISTOL -> clamp(0.245F + 0.0028F * (var2 - 17), 0.18F, 0.37F);
         case SMG -> clamp(0.34F + 0.0028F * (var2 - 30), 0.26F, 0.52F);
         case RIFLE -> clamp(0.56F + 0.0028F * (var2 - 30), 0.34F, 0.74F);
         case HEAVY -> clamp(0.48F + 0.004F * (var2 - 20), 0.34F, 0.64F);
         case LARGE -> clamp(0.62F + 0.002F * (var2 - 40), 0.42F, 0.82F);
         case GRENADE_BOX -> clamp(1.0F + 0.002F * (var2 - 40), 0.92F, 1.18F);
         case CLIP -> 0.24F;
         case CYLINDER -> 0.24F;
      };
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   public static float ground(MagData var0, int var1) {
      return target(family(var0), var1) * ammoFactor(family(var0), var0.ammo() == null ? "" : var0.ammo().toString()) * 1.0F;
   }

   static float handSize(MagData var0, int var1, boolean var2) {
      if (var0.isClip()) {
         return var2 ? HeldVisualRev24.size(0.3F, var0, var2) : HeldVisualRev24.size(0.22F, var0, var2);
      }

      MagazineScale.Family var3 = family(var0);
      float var4 = groundBase151(var0, var1);
      return HeldVisualRev24.size(clipFallback1513((var2 ? firstTarget(var3, var4) : var4) * 1.0F, var0), var0, var2);
   }

   static float handTarget(MagazineScale.Family var0, int var1, boolean var2) {
      float var3 = target(var0, var1);
      return (var2 ? firstTarget(var0, var3) : var3) * 1.0F;
   }

   static float firstTarget(MagazineScale.Family var0, float var1) {
      return switch (var0) {
         case PISTOL -> Math.max(1.7F, var1 * 6.5F);
         case SMG -> Math.max(2.05F, var1 * 5.6F);
         case RIFLE, HEAVY -> Math.max(2.35F, var1 * 5.2F);
         case LARGE, GRENADE_BOX -> Math.min(2.35F, var1 * 4.3F);
         case CLIP -> Math.max(1.45F, var1 * 7.0F);
         case CYLINDER -> Math.max(1.45F, var1 * 6.0F);
      };
   }

   static float ammoFactor(MagazineScale.Family var0, String var1) {
      String var2 = norm(path(var1));
      if (var0 != MagazineScale.Family.CLIP && var0 != MagazineScale.Family.CYLINDER) {
         return switch (var2) {
            case "22wmr", "32acp", "765x20mm", "46x30", "57x28" -> 0.9F;
            case "45acp", "50ae", "357mag", "500mag", "762x39", "9x39mm", "300blk" -> 1.06F;
            case "308", "762x51", "762x54", "762x54r", "792x57", "3006", "338", "nm338", "68tvcm" -> 1.1F;
            case "50bmg", "127x108", "127x55", "408ct", "12g", "184" -> 1.13F;
            default -> 1.0F;
         };
      } else {
         return 1.0F;
      }
   }

   public static float ground(int var0, boolean var1) {
      return target(var1 ? MagazineScale.Family.CLIP : MagazineScale.Family.RIFLE, var0) * 1.0F;
   }

   static float handSize(int var0, boolean var1, boolean var2) {
      return handTarget(var1 ? MagazineScale.Family.CLIP : MagazineScale.Family.RIFLE, var0, var2);
   }

   static boolean type38(String var0) {
      if (var0 == null) {
         return false;
      }

      String var1 = var0.substring(var0.indexOf(58) + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
      return var1.matches(".*type38(?:[^0-9].*|$)") || var1.matches(".*arisaka38(?:[^0-9].*|$)");
   }

   static float thirdScale(float var0, float var1, float var2) {
      double var3 = (double)var0 * var1 * var2;
      return Double.isFinite(var3) && var0 > 0.0F && var1 > 0.0F && var2 > 0.0F ? (float)Math.max(0.05, Math.min(4.0, Math.cbrt(var3))) : 0.6F;
   }

   static float held(float var0, float var1) {
      return Float.isFinite(var0) && !(var0 <= 0.0F) && Float.isFinite(var1) && !(var1 <= 0.0F) ? Math.min(var1, 1.2F / var0) : 1.0F;
   }

   public static float guiMultiplier(MagData var0) {
      return HeldVisualRev24.gui(guiFill(family(var0)) / 0.76F, var0);
   }

   static float guiFill(MagazineScale.Family var0) {
      return switch (var0) {
         case PISTOL -> 0.64F;
         case SMG -> 0.8F;
         default -> 0.98F;
         case CLIP -> 0.72F;
         case CYLINDER -> 0.66F;
      };
   }

   static float guiFill(String var0, boolean var1) {
      if (var1) {
         return 0.72F;
      }

      String var2 = var0 == null ? "" : var0.toLowerCase(Locale.ROOT);
      return var2.contains("pistol") ? 0.66F : 0.98F;
   }

   static void anchorLegacyRev24(ItemDisplayContext var0, PoseStack var1, MagData var2, int var3) {
      String var4 = var0.name();
      if (var4.startsWith("FIRST_PERSON")) {
         MagazineScale.Family var5 = family(var2);
         boolean var6 = var5 == MagazineScale.Family.PISTOL || var5 == MagazineScale.Family.CYLINDER || var5 == MagazineScale.Family.CLIP;
         double var7 = var4.contains("LEFT") ? -1.0 : 1.0;
         double var9 = var6 ? 0.04 : 0.12;
         double var11 = var5 == MagazineScale.Family.CLIP
            ? 0.24
            : (var5 == MagazineScale.Family.CYLINDER ? 0.68 : (var5 == MagazineScale.Family.PISTOL ? 0.7 : 0.34));
         var1.translate(var7 * var9, var11, -0.08);
      } else if (var4.startsWith("THIRD_PERSON")) {
         var1.translate(0.0, -0.08, 0.04);
      }
   }

   static MagazineScale.Fit fit(List<MagThumbnail.V> var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      float var7 = 0.0F;
      float var8 = 0.0F;
      double var9 = Math.cos(var7);
      double var11 = Math.sin(var7);
      double var13 = Math.cos(var8);
      double var15 = Math.sin(var8);
      double var17 = Math.cos(0.82F);
      double var19 = Math.sin(0.82F);
      double var21 = Math.cos(0.18F);
      double var23 = Math.sin(0.18F);
      double var25 = Double.POSITIVE_INFINITY;
      double var27 = var25;
      double var29 = Double.NEGATIVE_INFINITY;
      double var31 = var29;

      for (MagThumbnail.V var34 : var0) {
         double var35 = var34.x() - var1;
         double var37 = -(var34.y() - var2);
         double var39 = -(var34.z() - var3);
         double var41 = var13 * var35 - var15 * var37;
         double var43 = var15 * var35 + var13 * var37;
         double var45 = var39;
         double var47 = var41;
         double var49 = var9 * var43 - var11 * var45;
         double var51 = var11 * var43 + var9 * var45;
         double var53 = var17 * var47 + var19 * var51;
         double var55 = -var19 * var47 + var17 * var51;
         double var57 = var21 * var49 - var23 * var55;
         var25 = Math.min(var25, var53);
         var29 = Math.max(var29, var53);
         var27 = Math.min(var27, var57);
         var31 = Math.max(var31, var57);
      }

      double var59 = Math.max(var29 - var25, var31 - var27);
      return Double.isFinite(var59) && !(var59 < 1.0E-4)
         ? new MagazineScale.Fit(var7, var8, (float)(0.88 / var59), (float)((var25 + var29) * 0.5), (float)((var27 + var31) * 0.5))
         : new MagazineScale.Fit(var7, var8, 0.88F / Math.max(1.0E-4F, Math.max(var4, Math.max(var5, var6))), 0.0F, 0.0F);
   }

   private static float groundBase151(MagData var0, int var1) {
      return target(family(var0), var1) * ammoFactor(family(var0), var0.ammo() == null ? "" : var0.ammo().toString());
   }

   private static float clipFallback1513(float var0, MagData var1) {
      return var1.isClip() ? var0 * 2.0F : var0;
   }

   static void anchor(ItemDisplayContext var0, PoseStack var1, MagData var2, int var3) {
      double[] var4 = HeldVisualRev24.anchor(var2, HeldVisualRev24.first(var0), HeldVisualRev24.left(var0), HeldVisualRev24.punchy());
      if (var4 != null) {
         var1.translate(var4[0], var4[1], var4[2]);
      } else {
         anchorLegacyRev24(var0, var1, var2, var3);
      }
   }

   enum Family {
      PISTOL,
      SMG,
      RIFLE,
      HEAVY,
      LARGE,
      GRENADE_BOX,
      CLIP,
      CYLINDER;
   }

   record Fit(float ax, float az, float scale, float cx, float cy) {
   }
}
