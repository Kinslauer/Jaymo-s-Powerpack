package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState.StateType;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import vn.taczdof.port.GunTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.GameBalanceRev7;

public final class MagControls {
   public static void register() {
      cn.sh1rocu.tacz.api.event.PlayerTickEvent.START.register(event -> tick(event.getEntity(), false));
      cn.sh1rocu.tacz.api.event.PlayerTickEvent.END.register(event -> tick(event.getEntity(), true));
      net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ReloadEscrowRev16.cancel(handler.player));
      // Forge's LivingDeathEvent came before the death's drops; ALLOW_DEATH does too (a reload put back is harmless if
      // something then saves the player, as the pack's downed state does).
      net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
         ReloadEscrowRev16.cancel(entity);
         return true;
      });
   }

   private static final String ABSENT = "OverhaulMagazineRemoved";
   private static final String RES = "OverhaulReservedMagazine";
   private static final Map<Player, MagControls.Plan> PLANS = new WeakHashMap<>();
   private static final Map<Player, Long> LAST = new WeakHashMap<>();

   private static MagControls.GunInfo info(ItemStack var0) {
      IGun var1 = IGun.getIGunOrNull(var0);
      if (var1 != null && true && !var1.useInventoryAmmo(var0)) {
         Identifier var2 = var1.getGunId(var0);
         CommonGunIndex var3 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var2).orElse(null);
         if (var3 == null) {
            return null;
         }

         GunData var4 = var3.getGunData();
         if (var4 != null && var4.getAmmoId() != null && var4.getReloadData() != null && !var4.getReloadData().isInfinite()) {
            int var5 = AttachmentDataUtils.getAmmoCountWithAttachment(var0, var4);
            int var6 = AttachmentDataUtils.getMagExtendLevel(var0, var4);
            int var7 = var1.getCurrentAmmoCount(var0);
            if (var5 >= 1 && var5 <= 4096 && var7 >= 0 && var7 <= var5) {
               boolean var10;
               boolean var10000;
               label43: {
                  label42: {
                     String var8 = String.valueOf(var3.getType()).toLowerCase(Locale.ROOT);
                     String var9 = String.valueOf(var4.getScript()).toLowerCase(Locale.ROOT);
                     var10 = FeedProfiles.single(
                        var4.getBolt() == Bolt.MANUAL_ACTION
                           || var8.contains("shotgun")
                           || var8.contains("lever")
                           || var9.contains("lever_action")
                           || var9.contains("bolt_action"),
                        var2
                     );
                     if (MagData.supported(var2, var3) && var5 == MagData.cap(var4, var6)) {
                        if (var4.getScript() == null) {
                           break label42;
                        }

                        var4.getScript().toString();
                        String var10001 = "tacz:xmag_reload_logic";
                        if (true) {
                           break label42;
                        }
                     }

                     var10000 = false;
                     break label43;
                  }

                  var10000 = true;
               }

               boolean var11 = var10000;
               return new MagControls.GunInfo(var1, var3, new MagData(var2, var4.getAmmoId(), var1.getGunDisplayId(var0), var5, var6, var7), var10, var11);
            } else {
               return null;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static int tag(ItemStack var0, String var1) {
      CompoundTag var2 = StackTag.get(var0);
      return var2 == null ? 0 : var2.getIntOr(var1, 0);
   }

   public static boolean absent(ItemStack var0) {
      return !ExtrasRev104.magazine() ? false : tag(var0, "OverhaulMagazineRemoved") != 0;
   }

   private static void absent(ItemStack var0, boolean var1) {
      if (ExtrasRev104.magazine()) {
         StackTag.putInt(var0, "OverhaulMagazineRemoved", var1 ? 1 : 0);
      }
   }

   public static boolean selectable(ItemStack var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      try {
         MagControls.GunInfo var1 = info(var0);
         return var1 != null && var1.selectable;
      } catch (RuntimeException | LinkageError var2) {
         return false;
      }
   }

   public static boolean handlesUnload(ItemStack var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      try {
         if (excludeUnload1512(var0)) {
            return false;
         }

         MagControls.GunInfo var1 = info(var0);
         return var1 != null && (var1.single || var1.selectable);
      } catch (RuntimeException | LinkageError var2) {
         return false;
      }
   }

   private static boolean matches(MagData var0, MagControls.GunInfo var1) {
      boolean var10000;
      if (var0 != null && !var0.isClip() && var0.valid() && var0.rounds() > 0 && var0.gun().equals(var1.old.gun()) && var0.ammo().equals(var1.old.ammo())) {
         var0.capacity();
         var1.old.capacity();
         var0.variant();
         var1.old.variant();
         var10000 = PhysicalMagazine180.fits(var0, var1.old);
      } else {
         var10000 = false;
      }

      return var10000;
   }

   public static List<Integer> slots(Player var0, ItemStack var1) {
      MagazineCompatibility.trace(var0, var1);
      if (MagazineCompatibility.blockedStack(var0, var1)) {
         return MagazineCompatibility.emptySlots();
      }

      ArrayList var2 = new ArrayList();

      try {
         MagControls.GunInfo var3 = info(var1);
         if (var3 != null && var3.selectable) {
            var3.old.rounds();
            var3.old.capacity();
            if (tag(var1, "OverhaulReservedMagazine") == 0) {
               Inventory var4 = var0.getInventory();

               for (int var5 = 0; var5 < Math.min(36, var4.getContainerSize()); var5++) {
                  ItemStack var6 = ReloadEscrowRev16.readSlot(var4, var5);
                  if (var6.getCount() == 1 && matches(MagData.read(var6), var3)) {
                     var2.add(var5);
                  }
               }

               return var2;
            }
         }

         return var2;
      } catch (RuntimeException | LinkageError var7) {
         return var2;
      }
   }

   private static boolean ready(Player var0, ItemStack var1) {
      IGunOperator var2 = IGunOperator.fromLivingEntity(var0);
      ShooterDataHolder var3 = var2.getDataHolder();
      return var0.isAlive()
         && !var0.isSpectator()
         && var0.getMainHandItem() == var1
         && var3 != null
         && var3.currentGunItem != null
         && var3.currentGunItem.get() == var1
         && var3.reloadStateType != null
         && !var3.reloadStateType.isReloading()
         && !var3.isBolting
         && var2.getSynShootCoolDown() <= 0L
         && var2.getSynDrawCoolDown() <= 0L
         && var2.getSynMeleeCoolDown() <= 0L;
   }

   public static void request(Player var0, int var1, int var2, int var3, int var4) {
      if (ExtrasRev104.magazine()) {
         if (!MagazineCompatibility.blockedPlayer(var0)) {
            try {
               if (var0.level().isClientSide()) {
                  return;
               }

               ItemStack var5 = var0.getMainHandItem();
               MagControls.GunInfo var6 = info(var5);
               if (var6 == null || !ready(var0, var5) || var0.getInventory().getSelectedSlot() != var2 || var6.old.gun().toString().hashCode() != var3) {
                  return;
               }

               long var7 = System.nanoTime();
               Long var9 = LAST.get(var0);
               if (var9 != null && var7 - var9 < 100000000L) {
                  return;
               }

               LAST.put(var0, var7);
               if (var1 == -2) {
                  return;
               }

               if (var1 < 0 || var1 >= 36 || plan(var0, var5) != null || !slots(var0, var5).contains(var1)) {
                  return;
               }

               ItemStack var10 = var0.getInventory().getItem(var1);
               MagData var11 = MagData.read(var10);
               if (var11 == null || var11.rounds() != var4) {
                  return;
               }

               MagControls.Plan var12 = new MagControls.Plan(var5, var10, var1, var11);
               PLANS.put(var0, var12);

               try {
                  IGunOperator var13 = IGunOperator.fromLivingEntity(var0);
                  var13.reload();
                  if (var13.getDataHolder().reloadStateType != null && var13.getDataHolder().reloadStateType.isReloading()) {
                     var12.started = true;
                  } else {
                     PLANS.remove(var0);
                  }
               } catch (RuntimeException | LinkageError var14) {
                  PLANS.remove(var0);
                  throw var14;
               }
            } catch (RuntimeException | LinkageError var15) {
               System.err.println("[TaCZ Overhaul] magazine control rejected: " + var15);
            }
         }
      }
   }

   private static MagControls.Plan plan(LivingEntity var0, ItemStack var1) {
      if (var0 instanceof Player var2 && !var0.level().isClientSide()) {
         MagControls.Plan var3 = PLANS.get(var2);
         return var3 != null && var3.gun == var1 ? var3 : null;
      } else {
         return null;
      }
   }

   public static boolean special(LivingEntity var0, ItemStack var1) {
      return !ExtrasRev104.magazine() ? false : absent(var1) || plan(var0, var1) != null;
   }

   public static void early(LivingEntity var0, ItemStack var1, ShooterDataHolder var2) {
      if (ExtrasRev104.magazine()) {
         if (!MagazineCompatibility.blockedStack(var0, var1)) {
            try {
               if (!(
                  var0 instanceof Player var3
                     && !var0.level().isClientSide()
                     && !absent(var1)
                     && var2 != null
                     && var2.reloadStateType == StateType.EMPTY_RELOAD_FEEDING
                     && var2.reloadTimestamp >= 0L
               )) {
                  return;
               }

               MagControls.Plan var4 = plan(var0, var1);
               if (var4 == null || var4.done) {
                  return;
               }

               MagControls.GunInfo var5 = info(var1);
               if (var5 == null || var5.old.rounds() != 0 || tag(var1, "OverhaulReservedMagazine") != 0 || !validPlan(var3, var4, var5)) {
                  return;
               }

               GunData var6 = var5.index.getGunData();
               double var7 = var6.getReloadData().getFeed() == null ? 0.0 : var6.getReloadData().getFeed().getEmptyTime();
               Map var9 = var6.getScriptParam();
               if (var9 != null && var9.get(var5.old.variant() == 0 ? "empty_feed" : "empty_xmag_" + var5.old.variant() + "_feed") instanceof Number var11) {
                  var7 = var11.doubleValue();
               }

               if (GunTime.nowMillis() - var2.reloadTimestamp < EjectCueRev18.choose(var7, var1)) {
                  return;
               }

               ItemStack var17 = var5.old.stack();
               absent(var1, true);
               boolean var18 = false;

               try {
                  var18 = NativeMagazines.drop(var3, var17);
               } finally {
                  if (!var18) {
                     absent(var1, false);
                  }

                  var3.getInventory().setChanged();
               }
            } catch (RuntimeException | LinkageError var16) {
               System.err.println("[TaCZ Overhaul] selected early ejection skipped: " + var16);
            }
         }
      }
   }

   public static boolean blockReload(LivingEntity var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      ItemStack var1 = var0.getMainHandItem();
      return special(var0, var1) && Boolean.FALSE.equals(reloadOverride(var0, var1));
   }

   public static Integer creativeFeed(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (StrictMagRev146.strict(var0, var1)) {
         return StrictMagRev146.reservedOnly(var0, var1, var2, var3);
      } else if (!ExtrasRev104.magazine()) {
         return null;
      } else {
         Integer var10000 = ReloadEscrowRev16.feedReserved(var0, var1, var2, var3);
         if (var10000 != null) {
            return var10000;
         } else {
            return !IGunOperator.fromLivingEntity(var0).needCheckAmmo() && special(var0, var1) ? feed(var0, var1, var2, var3) : null;
         }
      }
   }

   private static boolean validPlan(Player var0, MagControls.Plan var1, MagControls.GunInfo var2) {
      return var1.snapshot != null
         && !var1.done
         && var0.getMainHandItem() == var1.gun
         && ReloadEscrowRev16.readSlot(var0.getInventory(), var1.slot) == var1.mag
         && var1.mag.getCount() == 1
         && var1.snapshot.equals(MagData.read(var1.mag))
         && matches(var1.snapshot, var2);
   }

   public static Boolean reloadOverride(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return StrictMagRev146.availability(null, var0, var1);
      }

      Boolean var10000 = ReloadEscrowRev16.reservedAvailable(var0, var1);
      if (var10000 != null) {
         return StrictMagRev146.availability(var10000, var0, var1);
      }

      if (MagazineCompatibility.blockedStack(var0, var1)) {
         return StrictMagRev146.availability(MagazineCompatibility.blockedOverride(var1), var0, var1);
      }

      if (var0 instanceof Player var2) {
         try {
            MagControls.GunInfo var3 = info(var1);
            if (var3 == null) {
               return StrictMagRev146.availability(absent(var1) ? Boolean.FALSE : null, var0, var1);
            }

            MagControls.Plan var4 = plan(var0, var1);
            if (var4 != null) {
               return StrictMagRev146.availability(var4.done || validPlan(var2, var4, var3), var0, var1);
            }

            List var5 = slots(var2, var1);
            if (absent(var1)) {
               return StrictMagRev146.availability(!noReplacementRev3(var5, var2, var1), var0, var1);
            }

            if (var0.level().isClientSide() && !var5.isEmpty()) {
               return StrictMagRev146.availability(true, var0, var1);
            }

            var10000 = null;
         } catch (RuntimeException | LinkageError var6) {
            return StrictMagRev146.availability(special(var0, var1) ? Boolean.FALSE : null, var0, var1);
         }

         return StrictMagRev146.availability(var10000, var0, var1);
      } else {
         return StrictMagRev146.availability(null, var0, var1);
      }
   }

   public static Integer feed(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (StrictMagRev146.strict(var0, var1)) {
         return StrictMagRev146.reservedOnly(var0, var1, var2, var3);
      }

      if (!ExtrasRev104.magazine()) {
         return null;
      }

      Integer var10000 = ReloadEscrowRev16.feedReserved(var0, var1, var2, var3);
      if (var10000 != null) {
         return var10000;
      }

      if (MagazineCompatibility.blockedStack(var0, var1)) {
         return MagazineCompatibility.blockedFeed(var0, var1);
      }

      if (var0 instanceof Player var4 && !var0.level().isClientSide() && special(var0, var1)) {
         try {
            if (var2 != null
               && var2.reloadStateType != null
               && var2.reloadStateType.isReloading()
               && var2.currentGunItem != null
               && var2.currentGunItem.get() == var1
               && var4.getMainHandItem() == var1) {
               MagControls.GunInfo var5 = info(var1);
               if (var5 != null
                  && var5.selectable
                  && var3 > 0
                  && feedSizeRev3(var3, var5.old.capacity() - var5.old.rounds(), var1)
                  && tag(var1, "OverhaulReservedMagazine") == 0) {
                  MagControls.Plan var6 = plan(var0, var1);
                  if (var6 != null && var6.done) {
                     return 0;
                  }

                  if (var6 == null) {
                     List var7 = slots(var4, var1);
                     if (var7.isEmpty()) {
                        return virtualFeedRev3(var4, var1, var5);
                     }

                     int var8 = (Integer)var7.get(ThreadLocalRandom.current().nextInt(var7.size()));
                     ItemStack var9 = ReloadEscrowRev16.readSlot(var4.getInventory(), var8);
                     var6 = new MagControls.Plan(var1, var9, var8, MagData.read(var9));
                     PLANS.put(var4, var6);
                  }

                  if (!validPlan(var4, var6, var5)) {
                     return 0;
                  }

                  Inventory var15 = var4.getInventory();
                  boolean var16 = absent(var1);
                  ItemStack var17 = var16 ? ItemStack.EMPTY : var5.old.stack();
                  int var10 = var5.old.rounds();
                  CreativeAmmoRev10.retainSource(var15, var6.slot, var17, var4);

                  try {
                     var5.gun.setCurrentAmmoCount(var1, var6.snapshot.rounds());
                     absent(var1, false);
                  } catch (RuntimeException | LinkageError var13) {
                     CreativeAmmoRev10.retainSource(var15, var6.slot, var6.mag, var4);
                     var5.gun.setCurrentAmmoCount(var1, var10);
                     absent(var1, var16);
                     throw var13;
                  }

                  var6.done = true;
                  PhysicalMagazine180.install(var1, var6.snapshot);
                  var6.started = true;
                  if (!var16 && var10 == 0) {
                     try {
                        if (NativeMagazines.drop(var4, var17)) {
                           CreativeAmmoRev10.retainSource(var15, var6.slot, ItemStack.EMPTY, var4);
                        }
                     } catch (RuntimeException | LinkageError var12) {
                     }
                  }

                  var15.setChanged();
                  return 0;
               } else {
                  return 0;
               }
            } else {
               return 0;
            }
         } catch (RuntimeException | LinkageError var14) {
            System.err.println("[TaCZ Overhaul] selected magazine feed stopped: " + var14);
            return 0;
         }
      } else {
         return null;
      }
   }

   static void tick(Player player, boolean end) {
      if (ExtrasRev104.magazine()) {
         ReloadEscrowRev16.check(player);
         if (end && !player.level().isClientSide()) {
            Player var1 = player;
            repairInstalledRev4(var1);
            MagControls.Plan var2 = PLANS.get(var1);
            if (var2 != null) {
               try {
                  ShooterDataHolder var3 = IGunOperator.fromLivingEntity(var1).getDataHolder();
                  boolean var4 = var3 != null && var3.reloadStateType != null && var3.reloadStateType.isReloading();
                  if (var1.getMainHandItem() != var2.gun || !var1.isAlive()) {
                     PLANS.remove(var1);
                     return;
                  }

                  if (var4) {
                     var2.started = true;
                  } else if (var2.started || System.nanoTime() > var2.expires) {
                     PLANS.remove(var1);
                  }
               } catch (RuntimeException | LinkageError var5) {
                  PLANS.remove(var1);
               }
            }
         }
      }
   }

   public static boolean excludeUnload1512(ItemStack var0) {
      IGun var1 = IGun.getIGunOrNull(var0);
      if (var1 != null) {
         Identifier var2 = var1.getGunId(var0);
         if (!FeedProfiles.revolver(var2) && !specialName1512(String.valueOf(var2))) {
            CommonGunIndex var3 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var2).orElse(null);
            if (var3 != null) {
               GunData var4 = var3.getGunData();
               if (var4 != null && !manualExcluded1512(var4, var3) && !specialName1512(var3.getType())) {
                  return specialName1512(String.valueOf(var4.getScript()));
               }
            }
         }
      }

      return true;
   }

   private static boolean manualExcluded1512(GunData var0, CommonGunIndex var1) {
      return GameBalanceRev7.manualIndex(var1) ? false : var0.getBolt() == Bolt.MANUAL_ACTION && !String.valueOf(var1.getType()).matches("(?i).*shotgun.*");
   }

   private static boolean specialName1512(String var0) {
      return String.valueOf(var0)
         .matches(
            "(?i).*(?:revolver|bolt[_ -]?action|lever[_ -]?action|winchester|marlin|henry|(?:^|[:_])m?18(?:60|66|73|76|86|92|94)(?:$|[_-].*)|(?:^|[:_])m?19(?:92|94)(?:$|[_-].*)|(?:^|[:_])m?336(?:$|[_-].*)).*"
         );
   }

   public static boolean creativeReplacementRev3(Player var0, ItemStack var1) {
      return false;
   }

   public static boolean blockEmptySelectionRev3(Player var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return StrictMagRev146.blockEmpty(false, var0, var1);
      } else {
         return !creativeReplacementRev3(var0, var1) ? StrictMagRev146.blockEmpty(absent(var1), var0, var1) : StrictMagRev146.blockEmpty(false, var0, var1);
      }
   }

   private static boolean noReplacementRev3(List var0, Player var1, ItemStack var2) {
      return !creativeReplacementRev3(var1, var2) ? var0.isEmpty() : false;
   }

   private static Integer virtualFeedRev3(Player var0, ItemStack var1, MagControls.GunInfo var2) {
      if (creativeReplacementRev3(var0, var1)) {
         var2.gun.setCurrentAmmoCount(var1, var2.old.capacity());
         absent(var1, false);
         var0.getInventory().setChanged();
         System.out.println("[TaCZ Overhaul][MAG_CONTROL_REV3] creative replacement installed (no loaded mag in inventory)");
      }

      return 0;
   }

   private static boolean feedSizeRev3(int var0, int var1, ItemStack var2) {
      if (var0 != var1) {
         return absent(var2) ? selectable(var2) : false;
      } else {
         return true;
      }
   }

   private static void repairInstalledRev4(Player var0) {
      try {
         ItemStack var1 = var0.getMainHandItem();
         if ((absent(var1) || tag(var1, "OverhaulReservedMagazine") != 0) && handlesUnload(var1) && IGun.getIGunOrNull(var1).getCurrentAmmoCount(var1) > 0) {
            IGunOperator var2 = IGunOperator.fromLivingEntity(var0);
            ShooterDataHolder var3 = var2.getDataHolder();
            if (var3 != null && var3.reloadStateType != null && !var3.reloadStateType.isReloading()) {
               absent(var1, false);
               StackTag.putInt(var1, "OverhaulReservedMagazine", 0);
               var0.getInventory().setChanged();
               System.out.println("[TaCZ Overhaul][MAG_CONTROL_REV3] repaired magazine state after confirmed ammo feed");
            }
         }
      } catch (RuntimeException | LinkageError var4) {
      }
   }

   private static MagControls.Plan pendingPlanRev4(LivingEntity var0, ItemStack var1) {
      MagControls.Plan var10000 = plan(var0, var1);
      return var10000 != null && var10000.done ? null : var10000;
   }

   static MagData loaded180(ItemStack var0) {
      return info(var0).old;
   }

   private record GunInfo(IGun gun, CommonGunIndex index, MagData old, boolean single, boolean selectable) {
   }

   private static final class Plan {
      final ItemStack gun;
      final ItemStack mag;
      final int slot;
      final MagData snapshot;
      final long expires;
      boolean done;
      boolean started;

      Plan(ItemStack var1, ItemStack var2, int var3, MagData var4) {
         this.gun = var1;
         this.mag = var2;
         this.slot = var3;
         this.snapshot = var4;
         this.expires = System.nanoTime() + 2000000000L;
      }
   }
}
