package vn.taczdof.limb;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.GunProperty;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.ExtraDamage.DistanceDamagePair;
import com.tacz.guns.resource.pojo.data.gun.InaccuracyType;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.Map.Entry;

final class ConditionStatsRev173 {
   private static final Map<AttachmentCacheProperty, Map<GunProperty<?>, ConditionStatsRev173.Value>> memo = new WeakHashMap<>();

   static float ap(float var0) {
      return 1.0F - 0.2F * ConditionMathRev172.severity(var0);
   }

   static float dispersion(float var0) {
      return 1.0F + 0.35F * ConditionMathRev172.severity(var0);
   }

   static float ads(float var0) {
      return 1.0F;
   }

   static float speed(float var0) {
      return 1.0F - 0.18F * ConditionMathRev172.severity(var0);
   }

   static float range(float var0) {
      return 1.0F;
   }

   static float rpm(float var0) {
      return 1.0F - 0.15F * ConditionMathRev172.severity(var0);
   }

   static synchronized void apply(AttachmentCacheProperty var0, float var1) {
      apply(var0, var1, false);
   }

   static synchronized void apply(AttachmentCacheProperty var0, float var1, boolean var2) {
      if (var0 != null) {
         try {
            Map var3 = memo.computeIfAbsent(var0, var0x -> new HashMap<>());
            scale(var0, var3, GunProperties.AMMO_SPEED, speed(var1));
            scale(var0, var3, GunProperties.ROUNDS_PER_MINUTE, rpm(var1));
            scaleDamage(var0, var3, WeaponWearProfileRev177.damage(var1, var2));
            scale(var0, var3, GunProperties.ARMOR_IGNORE, ap(var1));
            scaleSpread(var0, var3, dispersion(var1));
         } catch (RuntimeException | LinkageError var4) {
         }
      }
   }

   static synchronized Object baseline(AttachmentCacheProperty var0, GunProperty<?> var1) {
      Object var2 = var0.getCache(var1);
      Map var3 = memo.get(var0);
      ConditionStatsRev173.Value var4 = var3 == null ? null : (ConditionStatsRev173.Value)var3.get(var1);
      return var4 != null && var2 == var4.applied ? var4.base : var2;
   }

   static void scale(AttachmentCacheProperty var0, Map<GunProperty<?>, ConditionStatsRev173.Value> var1, GunProperty var2, float var3) {
      Object var4 = var0.getCache(var2);
      if (var4 instanceof Number) {
         ConditionStatsRev173.Value var5 = (ConditionStatsRev173.Value)var1.get(var2);
         Object var6 = var5 != null && var4 == var5.applied ? var5.base : var4;
         if (var6 instanceof Number var7 && Double.isFinite(var7.doubleValue())) {
            Object var8;
            if (var3 == 1.0F) {
               var8 = var6;
               var1.remove(var2);
            } else if (var6 instanceof Integer) {
               var8 = Math.max(1, Math.round(var7.intValue() * var3));
            } else {
               if (!(var6 instanceof Float)) {
                  return;
               }

               var8 = var7.floatValue() * var3;
            }

            if (!Objects.equals(var4, var8)) {
               var0.setCache(var2, var8);
            } else {
               var8 = var4;
            }

            if (var3 != 1.0F) {
               var1.put(var2, new ConditionStatsRev173.Value(var6, var8));
            }
         }
      }
   }

   static void scaleSpread(AttachmentCacheProperty var0, Map<GunProperty<?>, ConditionStatsRev173.Value> var1, float var2) {
      Map var3 = (Map)var0.getCache(GunProperties.INACCURACY);
      if (var3 != null && !var3.isEmpty()) {
         ConditionStatsRev173.Value var4 = (ConditionStatsRev173.Value)var1.get(GunProperties.INACCURACY);
         Map var5 = var4 != null && var3 == var4.applied ? (Map)var4.base : var3;
         if (var2 == 1.0F) {
            if (var3 != var5) {
               var0.setCache(GunProperties.INACCURACY, var5);
            }

            var1.remove(GunProperties.INACCURACY);
         } else {
            if (var3 != var5 && var3.size() == var5.size()) {
               boolean var6 = true;

               for (Entry<?, ?> var8 : ((Map<?, ?>)var5).entrySet()) {
                  Float var9 = (Float)var8.getValue();
                  Float var10 = var9 != null && Float.isFinite(var9) && !(var9 < 0.0F) ? var9 * var2 : var9;
                  if (!var3.containsKey(var8.getKey()) || !Objects.equals(var3.get(var8.getKey()), var10)) {
                     var6 = false;
                     break;
                  }
               }

               if (var6) {
                  return;
               }
            }

            Map<InaccuracyType, Float> var11 = new HashMap<InaccuracyType, Float>((Map<InaccuracyType, Float>)var5);
            var11.replaceAll((var1x, var2x) -> var2x != null && Float.isFinite(var2x) && !(var2x < 0.0F) ? var2x * var2 : var2x);
            if (!var11.equals(var3)) {
               var0.setCache(GunProperties.INACCURACY, var11);
            } else {
               var11 = var3;
            }

            var1.put(GunProperties.INACCURACY, new ConditionStatsRev173.Value(var5, var11));
         }
      }
   }

   static void scaleDamage(AttachmentCacheProperty var0, Map<GunProperty<?>, ConditionStatsRev173.Value> var1, float var2) {
      LinkedList var3 = (LinkedList)var0.getCache(GunProperties.DAMAGE);
      if (var3 != null && !var3.isEmpty()) {
         ConditionStatsRev173.Value var4 = (ConditionStatsRev173.Value)var1.get(GunProperties.DAMAGE);
         LinkedList var5 = var4 != null && var3 == var4.applied ? (LinkedList)var4.base : var3;
         if (var2 == 1.0F) {
            if (var3 != var5) {
               var0.setCache(GunProperties.DAMAGE, var5);
            }

            var1.remove(GunProperties.DAMAGE);
         } else {
            if (var3 != var5 && var3.size() == var5.size()) {
               boolean var6 = true;
               Iterator var7 = var3.iterator();
               Iterator var8 = var5.iterator();

               while (var7.hasNext()) {
                  DistanceDamagePair var9 = (DistanceDamagePair)var7.next();
                  DistanceDamagePair var10 = (DistanceDamagePair)var8.next();
                  if (Float.compare(var9.getDamage(), var10.getDamage() * var2) != 0) {
                     var6 = false;
                     break;
                  }
               }

               if (var6) {
                  return;
               }
            }

            LinkedList var11 = new LinkedList();

            for (DistanceDamagePair var13 : (List<DistanceDamagePair>)var5) {
               var11.add(new DistanceDamagePair(var13.getDistance(), var13.getDamage() * var2));
            }

            var0.setCache(GunProperties.DAMAGE, var11);
            var1.put(GunProperties.DAMAGE, new ConditionStatsRev173.Value(var5, var11));
         }
      }
   }

   record Value(Object base, Object applied) {
   }
}
