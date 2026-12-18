package vn.taczdof.limb;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.AttachmentPropertyEvent;
import com.tacz.guns.api.event.common.GunFireEvent;
import vn.taczdof.port.GunFired;
import java.util.List;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.InaccuracyType;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class WeaponConditionRev172 {
   static final String TAG = "TaCZOverhaulWear172";
   private static final Map<AttachmentCacheProperty, WeaponConditionRev172.Spread> spread = new WeakHashMap<>();
   private static boolean registered;
   private static boolean warnedWear;
   private static boolean warnedStats;
   private static boolean warnedJam;
   private static boolean warnedSync;
   private static final Method EXTERNAL = externalMethod();

   private static Method externalMethod() {
      try {
         return Class.forName("mod.cdv.gdb.DataLookup", false, WeaponConditionRev172.class.getClassLoader()).getMethod("getModifiers", ItemStack.class);
      } catch (ReflectiveOperationException | LinkageError var1) {
         return null;
      }
   }

   static boolean external(ItemStack var0) {
      if (EXTERNAL == null) {
         return false;
      }

      try {
         return EXTERNAL.invoke(null, var0) != null;
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var2) {
         return true;
      }
   }

   public static void register() {
      if (!registered) {
         registered = true;

         try {
            GunFired.SERVER.register(WeaponConditionRev172::fired);
            AttachmentPropertyEvent.CALLBACK.register(WeaponConditionRev172::attachment);
            GunRepairRev174.register();
            GunJamRev173.init();
            System.out.println("[TaCZ Overhaul][WEAR177] Registered server post-fire wear (survival + creative)");
         } catch (RuntimeException | LinkageError var1) {
            System.err.println("[TaCZ Overhaul][Condition172] Registration unavailable: " + var1);
         }
      }
   }

   static boolean gun(ItemStack var0) {
      try {
         return var0 != null && !var0.isEmpty() && IGun.getIGunOrNull(var0) != null;
      } catch (RuntimeException | LinkageError var2) {
         return false;
      }
   }

   /** LR Tactical's melee weapons wear too in the original; LR Tactical isn't in the pack, so nothing is a melee weapon here. */
   static boolean melee(ItemStack var0) {
      return false;
   }

   public static int wear(ItemStack var0) {
      CompoundTag var1 = StackTag.get(var0);
      return var1 == null ? 0 : ConditionMathRev172.clamp(var1.getIntOr("TaCZOverhaulWear172", 0));
   }

   static void spend(ItemStack var0, int var1) {
      int var2 = wear(var0);
      int var3 = ConditionMathRev172.spend(var2, var1);
      if (var3 != var2) {
         StackTag.putInt(var0, "TaCZOverhaulWear172", var3);
      }
   }

   static float meleeCondition(ItemStack var0) {
      return 1.0F;
   }

   static boolean survival(LivingEntity var0) {
      return var0 instanceof Player var1 && !var1.getAbilities().instabuild && !var1.level().isClientSide();
   }

   static ItemStack meleeStack(DamageSource var0) {
      if (var0 != null && var0.getEntity() instanceof Player var1 && var0.getDirectEntity() == var1 && survival(var1)) {
         ItemStack var3 = var1.getMainHandItem();
         return melee(var3) ? var3 : null;
      } else {
         return null;
      }
   }

   public static void fired(GunFireEvent var0) {
      Player var1;
      ItemStack var2;
      int var3;
      int var4;
      try {
         if (!var0.getLogicalSide().isServer() || !(var0.getShooter() instanceof Player var5 && !var5.level().isClientSide())) {
            return;
         }

         var1 = var5;
         var2 = var0.getGunItemStack();
         if (!gun(var2) || external(var2)) {
            return;
         }

         var3 = wear(var2);
         spend(var2, WeaponWearProfileRev177.units(var2));
         var4 = wear(var2);
         if (var3 != var4 && (var3 == 0 || var3 / 500 != var4 / 500)) {
            System.out
               .println(
                  "[TaCZ Overhaul][WEAR177] " + GunJamRev173.id(var2) + " wear=" + var3 + " -> " + var4 + " / 10000 creative=" + var1.getAbilities().instabuild
               );
         }
      } catch (RuntimeException | LinkageError var10) {
         if (!warnedWear) {
            warnedWear = true;
            System.err.println("[TaCZ Overhaul][WEAR177] wear update failed: " + var10);
         }

         return;
      }

      try {
         AttachmentCacheProperty var11 = IGunOperator.fromLivingEntity(var1).getCacheProperty();
         if (var11 != null) {
            applyGun(var11, ConditionMathRev172.fraction(var4), var2);
         }
      } catch (RuntimeException | LinkageError var9) {
         if (!warnedStats) {
            warnedStats = true;
            System.err.println("[TaCZ Overhaul][WEAR177] stat update failed: " + var9);
         }
      }

      boolean var12 = GunJamRev173.jammed(var2);

      try {
         GunJamRev173.afterShot(var1, var2);
      } catch (RuntimeException | LinkageError var8) {
         if (!warnedJam) {
            warnedJam = true;
            System.err.println("[TaCZ Overhaul][WEAR177] jam update failed: " + var8);
         }
      }

      if (var3 != var4 || var12 != GunJamRev173.jammed(var2)) {
         try {
            var1.getInventory().setChanged();
         } catch (RuntimeException | LinkageError var7) {
            if (!warnedSync) {
               warnedSync = true;
               System.err.println("[TaCZ Overhaul][WEAR177] inventory mark changed failed: " + var7);
            }
         }
      }
   }

   public static void attachment(AttachmentPropertyEvent var0) {
      try {
         ItemStack var1 = var0.getGunItem();
         if (gun(var1) && !external(var1)) {
            applyGun(var0.getCacheProperty(), ConditionMathRev172.fraction(wear(var1)), var1);
         }
      } catch (RuntimeException | LinkageError var2) {
      }
   }

   static synchronized void apply(AttachmentCacheProperty var0, float var1, boolean var2) {
      if (var0 != null) {
         ConditionStatsRev173.apply(var0, var1);
      }
   }

   static synchronized void applyGun(AttachmentCacheProperty var0, float var1, ItemStack var2) {
      if (var0 != null) {
         ConditionStatsRev173.apply(var0, var1, WeaponWearProfileRev177.heavy(var2));
      }
   }

   /** The local player's held gun shows its condition in its stats (called each client tick by the client entrypoint). */
   public static void clientCondition(Player var1) {
      try {
         ItemStack var2 = var1.getMainHandItem();
         if (gun(var2) && !external(var2)) {
            applyGun(IGunOperator.fromLivingEntity(var1).getCacheProperty(), ConditionMathRev172.fraction(wear(var2)), var2);
         }
      } catch (RuntimeException | LinkageError var3) {
      }
   }

   /** Condition and jam chance on a gun's tooltip (ItemTooltipCallback, registered by the client entrypoint). */
   public static void tooltip(ItemStack var1, List<Component> lines) {
      try {
         boolean var2 = gun(var1);
         boolean var3 = !var2 && melee(var1);
         if (!var2 && !var3 || var2 && external(var1)) {
            return;
         }

         float var4 = var2 ? ConditionMathRev172.fraction(wear(var1)) : meleeCondition(var1);
         lines.add(Component.literal(String.format(Locale.ROOT, "§7Condition: §6%.2f%%", var2 ? (10000 - wear(var1)) / 100.0 : var4 * 100.0F)));
         if (var2) {
            boolean var5 = GunJamRev173.eligible(var1);
            boolean var6 = GunJamRev173.jammed(var1);
            int kind = Jams.kind(var1);
            String var7 = var6
               ? (kind == Jams.FEED ? " §cJammed: feed jam (R)" : kind == Jams.EJECT ? " §cJammed: failure to eject (R)" : " §cJammed: misfire (R)")
               : (!var5 ? " (unavailable)" : (GunRepairRev174.heavy(var1) ? "" : ""));
            lines
               .add(
                  Component.literal(String.format(Locale.ROOT, "§7Jam chance: §6%.2f%%§7", var5 ? ConditionMathRev172.jamRisk(var4) * 100.0F : 0.0F) + var7)
               );
         } else {
            lines.add(Component.literal(String.format(Locale.ROOT, "Melee damage: %.0f%% of normal", ConditionMathRev172.damage(var4) * 100.0F)));
         }
      } catch (RuntimeException | LinkageError var8) {
      }
   }

   private record Spread(Map<InaccuracyType, Float> base, Map<InaccuracyType, Float> applied, float factor) {
   }
}
