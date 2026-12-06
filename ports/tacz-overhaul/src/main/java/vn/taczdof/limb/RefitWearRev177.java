package vn.taczdof.limb;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.modifier.IAttachmentModifier.DiagramsData;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.ExtraDamage.DistanceDamagePair;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.world.item.ItemStack;

public final class RefitWearRev177 {
   public static List<DiagramsData> rows(ItemStack var0, AttachmentCacheProperty var1, List<DiagramsData> var2) {
      try {
         if (GunRepairRev174.managed(var0) && var1 != null && var2 != null && !var2.isEmpty()) {
            float var3 = GunRepairRev174.condition(var0);
            if (ConditionMathRev172.severity(var3) == 0.0F) {
               return var2;
            }

            ArrayList var4 = new ArrayList(var2.size());

            for (DiagramsData var6 : var2) {
               String var7 = var6.titleKey();
               double var12;
               String var14;
               boolean var15;
               double var30;
               double var32;
               switch (var7.substring(var7.lastIndexOf(46) + 1)) {
                  case "rpm":
                     Object var36 = IGun.class.getMethod("getFireMode", ItemStack.class).invoke(IGun.getIGunOrNull(var0), var0);
                     if ("BURST".equals(String.valueOf(var36))) {
                        var4.add(var6);
                        continue;
                     }

                     if (!(ConditionStatsRev173.baseline(var1, GunProperties.ROUNDS_PER_MINUTE) instanceof Number var43)) {
                        var4.add(var6);
                        continue;
                     }

                     var30 = var43.doubleValue();
                     var32 = Math.max(1, Math.round((float)var30 * ConditionStatsRev173.rpm(var3)));
                     var12 = 1200.0;
                     var14 = "rpm";
                     var15 = true;
                     break;
                  case "damage":
                     if (!(ConditionStatsRev173.baseline(var1, GunProperties.DAMAGE) instanceof List var39)
                        || var39.isEmpty()
                        || !(var39.get(0) instanceof DistanceDamagePair var42)) {
                        var4.add(var6);
                        continue;
                     }

                     var30 = var42.getDamage();
                     var32 = var30 * WeaponWearProfileRev177.damage(var3, WeaponWearProfileRev177.heavy(var0));
                     var12 = 50.0;
                     var14 = "";
                     var15 = false;
                     break;
                  case "ammo_speed":
                     if (!(ConditionStatsRev173.baseline(var1, GunProperties.AMMO_SPEED) instanceof Number var38)) {
                        var4.add(var6);
                        continue;
                     }

                     var30 = var38.doubleValue();
                     var32 = var30 * ConditionStatsRev173.speed(var3);
                     var12 = 600.0;
                     var14 = "m/s";
                     var15 = true;
                     break;
                  case "armor_ignore":
                     if (ConditionStatsRev173.baseline(var1, GunProperties.ARMOR_IGNORE) instanceof Number var37) {
                        var30 = var37.doubleValue() * 100.0;
                        var32 = var30 * ConditionStatsRev173.ap(var3);
                        var4.add(row(var6, var30, var32, 100.0, "%", false));
                     } else {
                        var4.add(var6);
                     }
                     continue;
                  case "hipfire_inaccuracy":
                  case "sneak_inaccuracy":
                  case "lie_inaccuracy":
                  case "aim_inaccuracy":
                     String var18 = var7.substring(var7.lastIndexOf(46) + 1);

                     String var19 = switch (var18) {
                        case "hipfire_inaccuracy" -> "STAND";
                        case "sneak_inaccuracy" -> "SNEAK";
                        case "lie_inaccuracy" -> "LIE";
                        default -> "AIM";
                     };
                     if (ConditionStatsRev173.baseline(var1, GunProperties.INACCURACY) instanceof Map var44) {
                        Number var22 = null;

                        for (Entry<?, ?> var24 : ((Map<?, ?>)var44).entrySet()) {
                           if (var24.getKey() instanceof Enum var25 && var25.name().equals(var19) && var24.getValue() instanceof Number var26) {
                              var22 = var26;
                              break;
                           }
                        }

                        if (var22 != null && Double.isFinite(var22.doubleValue()) && !(var22.doubleValue() < 0.0)) {
                           var30 = var22.doubleValue();
                           var32 = var30 * ConditionStatsRev173.dispersion(var3);
                           if (var19.equals("AIM")) {
                              var4.add(
                                 row(
                                    var6,
                                    100.0 * Math.max(0.0, Math.min(1.0, 1.0 - var30)),
                                    100.0 * Math.max(0.0, Math.min(1.0, 1.0 - var32)),
                                    100.0,
                                    "%",
                                    false
                                 )
                              );
                           } else {
                              var4.add(spreadRow(var6, var30, var32));
                           }
                        } else {
                           var4.add(var6);
                        }
                        continue;
                     }

                     var4.add(var6);
                     continue;
                  default:
                     var4.add(var6);
                     continue;
               }

               var4.add(row(var6, var30, var32, var12, var14, var15));
            }

            return var4;
         } else {
            return var2;
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var28) {
         return var2;
      }
   }

   static DiagramsData spreadRow(DiagramsData var0, double var1, double var3) {
      if (Double.isFinite(var1) && Double.isFinite(var3) && !(var1 < 0.0) && !(var3 < var1)) {
         double var5 = Math.max(10.0, var3);
         double var7 = var3 - var1;
         String var9 = String.format(Locale.ROOT, "%.2f", var3);
         String var10 = var9 + String.format(Locale.ROOT, " §c(+%.2f)", var7);
         return new DiagramsData(var1 / var5, var7 / var5, var7, var0.titleKey(), var10, var10, var9, false);
      } else {
         return var0;
      }
   }

   static DiagramsData row(DiagramsData var0, double var1, double var3, double var5, String var7, boolean var8) {
      if (Double.isFinite(var1) && Double.isFinite(var3) && !(var1 < 0.0) && !(var5 <= 0.0)) {
         double var9 = Math.max(var5, var1);
         double var11 = var3 - var1;
         String var13 = var8 ? String.format(Locale.ROOT, "%d%s", Math.round(var3), var7) : String.format(Locale.ROOT, "%.2f%s", var3, var7);
         String var14 = var8
            ? String.format(Locale.ROOT, "%d", Math.round(var3) - Math.round(var1))
            : String.format(Locale.ROOT, "%.2f%s", var11, var7.equals("%") ? "%" : "");
         String var15 = var13 + " §c(" + var14 + ")";
         return new DiagramsData(var1 / var9, var11 / var9, var11, var0.titleKey(), var15, var15, var13, true);
      } else {
         return var0;
      }
   }
}
