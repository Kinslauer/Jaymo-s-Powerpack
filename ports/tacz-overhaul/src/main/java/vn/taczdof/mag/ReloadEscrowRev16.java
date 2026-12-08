package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ReloadState.StateType;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import vn.taczdof.port.GunTime;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class ReloadEscrowRev16 {
   private static final String CLIP = "OverhaulClipEscrow16";
   private static final Map<Player, ReloadEscrowRev16.Tx> ACTIVE = new IdentityHashMap<>();
   private static final ThreadLocal<ReloadEscrowRev16.Tx> CONTEXT = new ThreadLocal<>();

   private static Object field(Object var0, String var1) throws ReflectiveOperationException {
      Field var2 = var0.getClass().getDeclaredField(var1);
      var2.setAccessible(true);
      return var2.get(var0);
   }

   private static Object staticField(Class<?> var0, String var1) throws ReflectiveOperationException {
      Field var2 = var0.getDeclaredField(var1);
      var2.setAccessible(true);
      return var2.get(null);
   }

   private static Map<Object, Object> map(Class<?> var0, String var1) throws ReflectiveOperationException {
      return (Map<Object, Object>)staticField(var0, var1);
   }

   private static Object plan(Player var0, ItemStack var1) throws ReflectiveOperationException {
      Object var2 = map(MagControls.class, "PLANS").get(var0);
      return var2 != null && field(var2, "gun") == var1 ? var2 : null;
   }

   private static int choose(Player var0, ItemStack var1) throws ReflectiveOperationException {
      Object var2 = plan(var0, var1);
      if (var2 != null && !Boolean.TRUE.equals(field(var2, "done"))) {
         return (Integer)field(var2, "slot");
      }

      if (var2 != null) {
         map(MagControls.class, "PLANS").remove(var0);
      }

      int var3 = -1;
      int var4 = 0;
      Inventory var5 = var0.getInventory();

      for (int var7 : MagControls.slots(var0, var1)) {
         MagData var8 = MagData.read(var5.getItem(var7));
         if (var8 != null && var8.rounds() > var4) {
            var3 = var7;
            var4 = var8.rounds();
         }
      }

      return var3;
   }

   private static void makePlan(Player var0, ItemStack var1, int var2, ItemStack var3) throws ReflectiveOperationException {
      if (plan(var0, var1) == null) {
         Class var4 = Class.forName(MagControls.class.getName() + "$Plan");
         Constructor var5 = var4.getDeclaredConstructor(ItemStack.class, ItemStack.class, int.class, MagData.class);
         var5.setAccessible(true);
         map(MagControls.class, "PLANS").put(var0, var5.newInstance(var1, var3, var2, MagData.read(var3)));
      }
   }

   private static boolean server(LivingEntity var0) {
      return var0 instanceof Player && !var0.level().isClientSide();
   }

   private static boolean reloading(ShooterDataHolder var0) {
      return var0 != null && var0.reloadStateType != null && var0.reloadStateType.isReloading();
   }

   public static boolean start(AbstractGunItem var0, ShooterDataHolder var1, ItemStack var2, LivingEntity var3) {
      if (!StrictMagRev146.startAllowed(var3, var2)) {
         return false;
      }

      if (!ExtrasRev104.magazine()) {
         return var0.startReload(var1, var2, var3);
      }

      if (!server(var3)) {
         return var0.startReload(var1, var2, var3);
      }

      Player var4 = (Player)var3;
      if (ACTIVE.containsKey(var4)) {
         return false;
      }

      CompoundTag var5 = StackTag.get(var2);
      CompoundTag var6 = var5 == null ? null : var5.copy();
      boolean var7 = var0.startReload(var1, var2, var3);
      if (!var7) {
         return false;
      }

      try {
         Object var8 = map(ClipReload.class, "SESSIONS").get(var1);
         boolean var9 = var8 != null && field(var8, "gun") == var2 && (Long)field(var8, "stamp") == var1.reloadTimestamp;
         Object var10 = var9 ? field(var8, "choice") : null;
         boolean var11 = var10 != null;
         int var12 = var9 ? (var11 ? (Integer)field(var10, "slot") : -1) : choose(var4, var2);
         if (var12 >= 0 || var11 || var4.isCreative() && false) {
            Inventory var13 = var4.getInventory();
            ItemStack var14 = var12 >= 0 && var12 < 36 ? var13.getItem(var12) : ItemStack.EMPTY;
            if (var12 < 0 || !var14.isEmpty() && var14.getCount() == 1 && MagData.read(var14) != null) {
               if (var12 >= 0 && !var11) {
                  Object var15 = plan(var4, var2);
                  if (var15 != null && field(var15, "mag") != var14) {
                     return reject(var4, var1, var2, var6);
                  }

                  makePlan(var4, var2, var12, var14);
               }

               ReloadEscrowRev16.Tx var17 = new ReloadEscrowRev16.Tx(var4, var2, var6, var1, var12, var14, var11);
               ACTIVE.put(var4, var17);
               if (var12 >= 0) {
                  var13.setItem(var12, ItemStack.EMPTY);
                  var17.removed = true;
               }

               if (var11) {
                  StackTag.putBoolean(var2, "OverhaulClipEscrow16", true);
               }

               var13.setChanged();
               System.out.println("[TaCZ Overhaul][RELOAD_ESCROW] reserved slot=" + var12 + " clip=" + var11 + " creative=" + var17.creative);
               return true;
            } else {
               return reject(var4, var1, var2, var6);
            }
         } else {
            return strictMissingSlotRev146(var4, var1, var2, var6);
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var16) {
         System.err.println("[TaCZ Overhaul][RELOAD_ESCROW] start failed: " + var16);
         if (ACTIVE.containsKey(var4)) {
            cancel(var4);
         }

         return reject(var4, var1, var2, var6);
      }
   }

   private static boolean reject(Player var0, ShooterDataHolder var1, ItemStack var2, CompoundTag var3) {
      StackTag.set(var2, var3);
      clear(var0, var1);
      var0.getInventory().setChanged();
      return false;
   }

   private static void clear(Player var0, ShooterDataHolder var1) {
      try {
         map(MagControls.class, "PLANS").remove(var0);
         map(ClipReload.class, "SESSIONS").remove(var1);
      } catch (ReflectiveOperationException var3) {
         System.err.println(var3);
      }

      var1.reloadTimestamp = -1L;
      var1.reloadStateType = StateType.NOT_RELOADING;
   }

   public static ItemStack readSlot(Inventory var0, int var1) {
      ReloadEscrowRev16.Tx var2 = CONTEXT.get();
      return var2 != null && var2.inv == var0 && var1 == var2.slot ? var2.working : var0.getItem(var1);
   }

   public static boolean writeSlot(Inventory var0, int var1, ItemStack var2, Player var3) {
      ReloadEscrowRev16.Tx var4 = CONTEXT.get();
      if (var4 != null && var4.owner == var3 && var4.inv == var0 && var1 == var4.slot) {
         if (var2 != var4.source) {
            var4.fed = true;
         }

         if (!var4.creative) {
            var4.working = var2;
         }

         return true;
      } else {
         return false;
      }
   }

   public static Boolean reservedAvailable(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      ReloadEscrowRev16.Tx var2 = CONTEXT.get();
      return var2 != null && var2.owner == var0 && var2.gun == var1 && !var2.clip && var2.slot >= 0 ? !var2.fed : null;
   }

   public static Integer feedReserved(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      ReloadEscrowRev16.Tx var4 = CONTEXT.get();
      if (var4 == null || var4.owner != var0 || var4.gun != var1 || var4.data != var2 || var4.clip || var4.slot < 0) {
         return null;
      }

      if (!var4.fed && 1 > 0) {
         MagData var5 = MagData.read(var4.source);
         IGun var6 = IGun.getIGunOrNull(var1);
         if (var5 != null && var6 != null && !var5.isClip() && var5.rounds() > 0 && var5.gun().equals(var6.getGunId(var1))) {
            int var7 = var6.getCurrentAmmoCount(var1);
            boolean var8 = MagControls.absent(var1) || var4.ejected;
            ItemStack var10000;
            if (var8) {
               var10000 = ItemStack.EMPTY;
            } else {
               MagData var10 = MagControls.loaded180(var1);
               var10000 = new MagData(
                     var10.gun(), var10.ammo(), var6.getGunDisplayId(var1), var10.capacity(), var10.variant(), Math.max(0, Math.min(var10.capacity(), var7))
                  )
                  .stack();
            }

            ItemStack var9 = var10000;
            var6.setCurrentAmmoCount(var1, Math.min(var5.rounds(), var5.capacity()));
            StackTag.putInt(var1, "OverhaulLoadedMagLevel180", var5.variant());
            StackTag.putInt(var1, "OverhaulMagazineRemoved", 0);
            StackTag.putInt(var1, "OverhaulReservedMagazine", 0);
            var4.fed = true;
            if (!var4.creative) {
               var4.working = var9;
            }

            try {
               Object var13 = plan(var4.owner, var1);
               if (var13 != null) {
                  Field var11 = var13.getClass().getDeclaredField("done");
                  var11.setAccessible(true);
                  var11.setBoolean(var13, true);
               }
            } catch (ReflectiveOperationException var12) {
            }

            if (!var8 && var7 == 0 && !var9.isEmpty() && Boolean.TRUE.equals(routeDrop(var4.owner, var9)) && !var4.creative) {
               var4.working = ItemStack.EMPTY;
            }

            System.out.println("[TaCZ Overhaul][RELOAD_REV21] installed reserved magazine rounds=" + var5.rounds() + " requested=" + var3);
            return 0;
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   public static boolean busy(LivingEntity var0) {
      return !ExtrasRev104.magazine() ? false : server(var0) && ACTIVE.containsKey((Player)var0);
   }

   public static boolean keepReload(LivingEntity var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (!server(var0)) {
         return false;
      }

      ReloadEscrowRev16.Tx var1 = ACTIVE.get((Player)var0);
      return var1 != null && var1.owner.getMainHandItem() == var1.gun && var1.owner.isAlive();
   }

   public static boolean keepDraw(LivingEntity var0, Supplier<?> var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      } else if (keepReload(var0) && var1 != null) {
         ReloadEscrowRev16.Tx var2 = ACTIVE.get((Player)var0);
         return var1.get() == var2.gun;
      } else {
         return false;
      }
   }

   public static Boolean routeDrop(Player var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      ReloadEscrowRev16.Tx var2 = CONTEXT.get();
      if (var2 == null || var2.owner != var0) {
         return null;
      }

      if (var1.isEmpty()) {
         return true;
      }

      if (var2.clip) {
         var2.drops.add(var1.copy());
         return true;
      }

      if (var2.ejected) {
         return true;
      }

      CONTEXT.remove();

      try {
         if (NativeMagazines.drop(var0, var1.copy())) {
            var2.ejected = true;
            System.out.println("[TaCZ Overhaul][EJECT_REV18] old magazine dropped during reload");
            return true;
         } else {
            return false;
         }
      } finally {
         CONTEXT.set(var2);
      }
   }

   public static boolean deferDrop(Player var0, ItemStack var1) {
      return !ExtrasRev104.magazine() ? false : Boolean.TRUE.equals(routeDrop(var0, var1));
   }

   public static boolean clipReserved(ItemStack var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      CompoundTag var1 = StackTag.get(var0);
      return var1 != null && var1.getBooleanOr("OverhaulClipEscrow16", false);
   }

   public static ReloadState tick(AbstractGunItem var0, ShooterDataHolder var1, ItemStack var2, LivingEntity var3) {
      if (!ExtrasRev104.magazine()) {
         return var0.tickReload(var1, var2, var3);
      }

      if (!server(var3)) {
         return var0.tickReload(var1, var2, var3);
      }

      Player var4 = (Player)var3;
      ReloadEscrowRev16.Tx var5 = ACTIVE.get(var4);
      if (var5 == null) {
         return var0.tickReload(var1, var2, var3);
      }

      if (var5.gun == var2 && var4.getMainHandItem() == var2 && var5.data == var1 && var5.stamp == var1.reloadTimestamp && reloading(var1)) {
         CONTEXT.set(var5);

         ReloadState var6;
         try {
            cylinderEject187(var5);
            var6 = var0.tickReload(var1, var2, var3);
         } catch (RuntimeException | LinkageError var12) {
            CONTEXT.remove();
            cancel(var4);
            System.err.println("[TaCZ Overhaul][RELOAD_ESCROW] feed failed: " + var12);
            return new ReloadState();
         } finally {
            CONTEXT.remove();
         }

         if (var6 == null) {
            cancel(var4);
            return new ReloadState();
         }

         if (!var6.getStateType().isReloading()) {
            if (var4.getMainHandItem() != var2 || var5.slot >= 0 && !var5.fed) {
               ReloadState var7 = handleUnfedEnd(var5, var4, var2);
               if (var7 != null) {
                  return var7;
               }
            }

            commit(var5);
         }

         return var6;
      } else {
         System.out
            .println(
               "[TaCZ Overhaul][RELOAD_REV21] invalid active state: sameGun="
                  + (var5.gun == var2 && var4.getMainHandItem() == var2)
                  + " timestamp="
                  + (var5.stamp == var1.reloadTimestamp)
                  + " state="
                  + var1.reloadStateType
            );
         cancel(var4);
         return new ReloadState();
      }
   }

   private static void give(ReloadEscrowRev16.Tx var0, ItemStack var1) {
      if (var1 != null && !var1.isEmpty()) {
         Inventory var2 = var0.inv;
         if (var0.slot >= 0 && var2.getItem(var0.slot).isEmpty()) {
            var2.setItem(var0.slot, var1);
         } else if (!var2.add(var1) && !var1.isEmpty()) {
            NativeMagazines.drop(var0.owner, var1);
         }
      }
   }

   private static void commit(ReloadEscrowRev16.Tx var0) {
      ACTIVE.remove(var0.owner);

      try {
         map(MagControls.class, "PLANS").remove(var0.owner);
      } catch (ReflectiveOperationException var3) {
      }

      if (var0.clip && StackTag.get(var0.gun) != null) {
         StackTag.get(var0.gun).remove("OverhaulClipEscrow16");
      }

      give(var0, var0.creative ? var0.source : var0.working);

      for (ItemStack var2 : var0.drops) {
         if (!NativeMagazines.drop(var0.owner, var2)) {
            give(var0, var2);
         }
      }

      var0.inv.setChanged();
      System.out.println("[TaCZ Overhaul][RELOAD_ESCROW] committed");
   }

   public static void cancel(LivingEntity var0) {
      if (server(var0)) {
         Player var1 = (Player)var0;
         ReloadEscrowRev16.Tx var2 = ACTIVE.remove(var1);
         if (var2 != null) {
            StackTag.set(var2.gun, var2.before);
            if (var2.ejected) {
               StackTag.putInt(var2.gun, "OverhaulMagazineRemoved", 1);

               try {
                  IGun var3 = IGun.getIGunOrNull(var2.gun);
                  if (var3 != null) {
                     var3.setCurrentAmmoCount(var2.gun, 0);
                  }
               } catch (RuntimeException | LinkageError var4) {
                  System.err.println("[TaCZ Overhaul][EJECT_REV18] canceled gun state: " + var4);
               }
            }

            clear(var1, var2.data);
            if (var2.removed) {
               give(var2, var2.source);
            }

            var2.inv.setChanged();
            System.out.println("[TaCZ Overhaul][RELOAD_ESCROW] canceled; source refunded");
         }
      }
   }

   public static void check(Player var0) {
      if (server(var0)) {
         ReloadEscrowRev16.Tx var1 = ACTIVE.get(var0);
         if (var1 != null && (var0.getMainHandItem() != var1.gun || !var0.isAlive() || var1.data.reloadTimestamp != var1.stamp || !reloading(var1.data))) {
            cancel(var0);
         }
      }
   }

   public static boolean shootLocked(LivingEntity var0, ShooterDataHolder var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (server(var0)) {
         Player var2 = (Player)var0;
         boolean var3 = ACTIVE.containsKey(var2);
         check(var2);
         if (var3 || ACTIVE.containsKey(var2)) {
            return true;
         }
      }

      return reloading(var1) || var1 != null && var1.reloadTimestamp >= 0L;
   }

   private static boolean strictMissingSlotRev146(Player var0, ShooterDataHolder var1, ItemStack var2, CompoundTag var3) {
      return !StrictMagRev146.strictSurvival(var0, var2) ? true : reject(var0, var1, var2, var3);
   }

   private static void cylinderEject187(ReloadEscrowRev16.Tx var0) {
      if (!var0.clip && !var0.fed && !var0.ejected && var0.slot >= 0 && !MagControls.absent(var0.gun)) {
         MagData var1 = MagData.read(var0.source);
         if (var1 != null) {
            long var2 = TimingHudRev187.cue(String.valueOf(var1.gun()));
            if (var2 >= 0L && GunTime.nowMillis() - var0.stamp >= var2) {
               MagData var4 = MagControls.loaded180(var0.gun);
               if (var4 != null && var4.rounds() == 0 && var4.gun().equals(var1.gun()) && Boolean.TRUE.equals(routeDrop(var0.owner, var4.stack()))) {
                  StackTag.putInt(var0.gun, "OverhaulMagazineRemoved", 1);
               }
            }
         }
      }
   }

   private static ReloadState handleUnfedEnd(ReloadEscrowRev16.Tx var0, Player var1, ItemStack var2) {
      if (var1.getMainHandItem() == var2 && !var0.clip && !var0.fed && var0.slot >= 0) {
         IGun var3 = IGun.getIGunOrNull(var2);
         if (var3 != null && FeedProfiles.cylinder(var3.getGunId(var2))) {
            try {
               CONTEXT.set(var0);
               feedReserved(var1, var2, var0.data, 1);
            } finally {
               CONTEXT.remove();
            }

            if (var0.fed) {
               return null;
            }
         }
      }

      System.out.println("[TaCZ Overhaul][RELOAD_REV21] native ended without a confirmed exchange; refund");
      cancel(var1);
      return new ReloadState();
   }

   private static class Tx {
      final Player owner;
      final Inventory inv;
      final ItemStack gun;
      final ItemStack source;
      final CompoundTag before;
      final ShooterDataHolder data;
      final long stamp;
      final int slot;
      final boolean creative;
      final boolean clip;
      final ArrayList<ItemStack> drops = new ArrayList<>();
      ItemStack working;
      boolean fed;
      boolean removed;
      boolean ejected;

      Tx(Player var1, ItemStack var2, CompoundTag var3, ShooterDataHolder var4, int var5, ItemStack var6, boolean var7) {
         this.owner = var1;
         this.inv = var1.getInventory();
         this.gun = var2;
         this.before = var3;
         this.data = var4;
         this.stamp = var4.reloadTimestamp;
         this.slot = var5;
         this.source = var6;
         this.working = var6;
         this.creative = var1.isCreative();
         this.clip = var7;
      }
   }
}
