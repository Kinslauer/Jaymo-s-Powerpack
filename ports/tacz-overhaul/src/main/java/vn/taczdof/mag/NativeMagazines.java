package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState.StateType;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import vn.taczdof.port.GunTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class NativeMagazines {
   public static final NativeMagazineItem ITEM = new NativeMagazineItem(new Item.Properties()
      .setId(ResourceKey.create(Registries.ITEM, Identifier.parse("taczoverhaul:magazine"))).stacksTo(1));
   private static final Map<ShooterDataHolder, Long> FED = new WeakHashMap<>();
   private static final String EARLY = "OverhaulReservedMagazine";
   private static final String EARLY_CAP = "OverhaulReservedCapacity";
   private static final String EARLY_VAR = "OverhaulReservedVariant";
   private static final String EARLY_AMMO = "OverhaulReservedAmmo";

   public static void register() {
      Registry.register(BuiltInRegistries.ITEM, Identifier.parse("taczoverhaul:magazine"), ITEM);
      // Modern magazines follow the pack's future-only distribution, without a creative tab.
      MagControlNetwork.init();
   }

   static List<ItemStack> variants() {
      if (!ExtrasRev104.magazine()) {
         return List.of();
      }

      ArrayList var0 = new ArrayList();

      for (Entry var2 : TimelessAPI.getAllCommonGunIndex()) {
         try {
            CommonGunIndex var3 = (CommonGunIndex)var2.getValue();
            if (MagData.supported((Identifier)var2.getKey(), var3)) {
               GunData var4 = var3.getGunData();
               int[] var5 = var4.getExtendedMagAmmoAmount();

               for (int var6 = 0; var6 <= Math.min(32, var5 == null ? 0 : var5.length); var6++) {
                  int var7 = MagData.cap(var4, var6);
                  if (var7 > 0 && var7 <= 4096) {
                     var0.add(new MagData((Identifier)var2.getKey(), var4.getAmmoId(), null, var7, var6, 0).stack());
                  }
               }
            }
         } catch (RuntimeException | LinkageError var8) {
            System.err.println("[TaCZ Overhaul] Invalid magazine variant " + var2.getKey() + ": " + var8);
         }
      }

      return ClipReload.variants(var0);
   }

   public static ItemStack tabIcon() {
      ItemStack var4;
      label15: {
         try {
            Identifier var0 = Identifier.parse("tacz:m4a1");
            CommonGunIndex var1 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var0).orElse(null);
            if (MagData.supported(var0, var1)) {
               GunData var2 = var1.getGunData();
               var4 = new MagData(var0, var2.getAmmoId(), null, var2.getAmmoAmount(), 0, 0).stack();
               break label15;
            }
         } catch (RuntimeException | LinkageError var3) {
         }

         var4 = new MagData(Identifier.parse("tacz:m4a1"), Identifier.parse("tacz:556x45"), null, 30, 0, 0).stack();
         StackTag.putInt(var4, "OverhaulCreativeTabIcon", 1);
         return var4;
      }

      StackTag.putInt(var4, "OverhaulCreativeTabIcon", 1);
      return var4;
   }

   static NativeMagazines.Candidate candidate(LivingEntity var0, ItemStack var1) {
      if (!(var0 instanceof Player var2)) {
         return null;
      } else {
         IGun var3 = IGun.getIGunOrNull(var1);
         if (var3 != null && !var3.useInventoryAmmo(var1) && !var3.useDummyAmmo(var1)) {
            Identifier var4 = var3.getGunId(var1);
            CommonGunIndex var5 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var4).orElse(null);
            if (!MagData.supported(var4, var5)) {
               return null;
            }

            GunData var6 = var5.getGunData();
            Identifier var7 = var6.getScript();
            if (var7 != null) {
               var7.toString();
               String var10001 = "tacz:xmag_reload_logic";
               if (false) {
                  return null;
               }
            }

            int var8 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var6);
            int var9 = AttachmentDataUtils.getMagExtendLevel(var1, var6);
            int var10 = var3.getCurrentAmmoCount(var1);
            if (var8 > 0 && var8 <= 4096 && var8 == MagData.cap(var6, var9) && var10 >= 0 && var10 < var8) {
               MagData var11 = new MagData(var4, var6.getAmmoId(), var3.getGunDisplayId(var1), var8, var9, var10);
               NativeMagazines.Candidate var12 = null;
               Inventory var13 = var2.getInventory();

               for (int var14 = 0; var14 < Math.min(36, var13.getContainerSize()); var14++) {
                  MagData var15 = MagData.read(ReloadEscrowRev16.readSlot(var13, var14));
                  if (var15 != null
                     && var15.gun().equals(var4)
                     && var15.ammo().equals(var6.getAmmoId())
                     && var15.capacity() == var8
                     && var15.variant() == var9
                     && var15.rounds() > var10
                     && (var12 == null || var15.rounds() > var12.mag.rounds())) {
                     var12 = new NativeMagazines.Candidate(var14, var15, var11, var3);
                  }
               }

               return var12;
            } else {
               return null;
            }
         } else {
            return null;
         }
      }
   }

   private static int reservation(ItemStack var0) {
      CompoundTag var1 = StackTag.get(var0);
      return var1 == null ? 0 : var1.getIntOr("OverhaulReservedMagazine", 0);
   }

   private static boolean reservedMatches(ItemStack var0, GunData var1, int var2, int var3) {
      CompoundTag var4 = StackTag.get(var0);
      return var4 != null
         && var4.getIntOr("OverhaulReservedCapacity", 0) == var2
         && var4.getIntOr("OverhaulReservedVariant", 0) == var3
         && var1.getAmmoId().toString().equals(var4.getStringOr("OverhaulReservedAmmo", ""));
   }

   private static void clearReservation(ItemStack var0) {
      StackTag.putInt(var0, "OverhaulReservedMagazine", 0);
   }

   private static boolean defaultScript(GunData var0) {
      return var0.getScript() == null || var0.getScript().toString().equals("tacz:xmag_reload_logic");
   }

   static long ejectTime(double var0) {
      return Double.isFinite(var0) && !(var0 <= 0.0) ? Math.max(50L, Math.min(650L, Math.round(var0 * 1000.0 * 0.3))) : Long.MAX_VALUE;
   }

   public static void earlyEject(LivingEntity var0, ItemStack var1, ShooterDataHolder var2) {
      if (ExtrasRev104.magazine()) {
         if (MagControls.special(var0, var1)) {
            MagControls.early(var0, var1, var2);
         } else {
            try {
               if (!(
                  var0 instanceof Player var3
                     && !var3.level().isClientSide()
                     && var2 != null
                     && var2.reloadTimestamp >= 0L
                     && isEarlyEjectStateV9(var2, var1)
                     && reservation(var1) == 0
                     && !Objects.equals(FED.get(var2), var2.reloadTimestamp)
               )) {
                  return;
               }

               IGun var4 = IGun.getIGunOrNull(var1);
               if (var4 == null || var4.useInventoryAmmo(var1) || MagazineCompatibility.blockDummy(var4, var1, var0) || var4.getCurrentAmmoCount(var1) != 0) {
                  return;
               }

               Identifier var5 = var4.getGunId(var1);
               CommonGunIndex var6 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var5).orElse(null);
               if (!MagData.supported(var5, var6)) {
                  return;
               }

               GunData var7;
               if ((var7 = checkGunDataV9(var6, var1)) == null) {
                  return;
               }

               int var8 = AttachmentDataUtils.getMagExtendLevel(var1, var7);
               int var9 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var7);
               if (var9 <= 0 || var9 > 4096 || var9 != MagData.cap(var7, var8)) {
                  return;
               }

               double var10 = var7.getReloadData().getFeed() == null ? 0.0 : var7.getReloadData().getFeed().getEmptyTime();
               Map var12 = var7.getScriptParam();
               if (var12 != null && var12.get(var8 == 0 ? "empty_feed" : "empty_xmag_" + var8 + "_feed") instanceof Number var14) {
                  var10 = var14.doubleValue();
               }

               if (GunTime.nowMillis() - var2.reloadTimestamp < EjectCueRev18.choose(var10, var1)) {
                  return;
               }

               Inventory var26 = var3.getInventory();
               boolean var27 = !IGunOperator.fromLivingEntity(var0).needCheckAmmo();
               int var15 = -1;
               int var16 = 0;
               if (!var27) {
                  NativeMagazines.Candidate var17 = candidate(var0, var1);
                  if (var17 != null) {
                     var15 = var17.slot;
                     var16 = var17.mag.rounds();
                  } else {
                     for (int var18 = 0; var18 < Math.min(36, var26.getContainerSize()); var18++) {
                        MagData var19 = MagData.read(var26.getItem(var18));
                        if (var19 != null
                           && var19.gun().equals(var5)
                           && var19.ammo().equals(var7.getAmmoId())
                           && var19.capacity() == var9
                           && var19.variant() == var8
                           && var19.rounds() == 0) {
                           var15 = var18;
                           break;
                        }
                     }
                  }

                  if (var15 < 0) {
                     return;
                  }
               }

               ItemStack var28 = new MagData(var5, var7.getAmmoId(), var4.getGunDisplayId(var1), var9, var8, 0).stack();
               ItemStack var29 = var15 < 0 ? ItemStack.EMPTY : var26.getItem(var15);
               final int reservedCap = var9, reservedVariant = var8, reservedRounds = var16 + 1;
               final String reservedAmmo = var7.getAmmoId().toString();
               StackTag.edit(var1, var30 -> {
                  var30.putInt("OverhaulReservedCapacity", reservedCap);
                  var30.putInt("OverhaulReservedVariant", reservedVariant);
                  var30.putString("OverhaulReservedAmmo", reservedAmmo);
                  var30.putInt("OverhaulReservedMagazine", reservedRounds);
               });
               if (var15 >= 0) {
                  var26.setItem(var15, ItemStack.EMPTY);
               }

               boolean var20 = false;

               try {
                  var20 = drop(var3, var28);
               } finally {
                  if (!var20) {
                     if (var15 >= 0) {
                        var26.setItem(var15, var29);
                     }

                     clearReservation(var1);
                  }

                  var26.setChanged();
               }
            } catch (RuntimeException | LinkageError var25) {
               System.err.println("[TaCZ Overhaul] early magazine ejection skipped: " + var25);
            }
         }
      }
   }

   private static boolean hasReservedAmmo(ItemStack var0) {
      try {
         int var1 = reservation(var0);
         if (var1 <= 1) {
            return false;
         }

         IGun var2 = IGun.getIGunOrNull(var0);
         if (var2 == null) {
            return false;
         }

         Identifier var3 = var2.getGunId(var0);
         CommonGunIndex var4 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var3).orElse(null);
         if (!MagData.supported(var3, var4)) {
            return false;
         }

         GunData var5 = var4.getGunData();
         int var6 = AttachmentDataUtils.getAmmoCountWithAttachment(var0, var5);
         int var7 = AttachmentDataUtils.getMagExtendLevel(var0, var5);
         return defaultScript(var5) && var1 - 1 <= var6 && var1 - 1 > var2.getCurrentAmmoCount(var0) && reservedMatches(var0, var5, var6, var7);
      } catch (RuntimeException | LinkageError var8) {
         return false;
      }
   }

   public static boolean canReload(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (ClipReload.available(var0, var1)) {
         return true;
      }

      MagazineCompatibility.trace(var0, var1);

      try {
         return hasReservedAmmo(var1) || candidate(var0, var1) != null;
      } catch (RuntimeException | LinkageError var3) {
         return false;
      }
   }

   private static boolean spawnDropRev18(Player var0, ItemStack var1) {
      ItemEntity var2 = new ItemEntity(var0.level(), var0.getX(), var0.getY() + 0.12, var0.getZ(), var1);
      var2.setDefaultPickUpDelay();
      return var0.level().addFreshEntity(var2);
   }

   public static void emptyReloadCompleted(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (ExtrasRev104.magazine()) {
         if (MagazineCompatibility.fed(var1, var3)) {
            if (!MagControls.special(var0, var1)) {
               try {
                  if (!(
                     var0 instanceof Player var4
                        && !var4.level().isClientSide()
                        && var2 != null
                        && var3 == 0
                        && var2.reloadTimestamp >= 0L
                        && !Objects.equals(FED.get(var2), var2.reloadTimestamp)
                  )) {
                     return;
                  }

                  if (!isCompletedEjectStateV9(var2, var1)) {
                     return;
                  }

                  IGun var5 = IGun.getIGunOrNull(var1);
                  if (var5 == null || var5.useInventoryAmmo(var1) || MagazineCompatibility.blockDummy(var5, var1, var0) || var5.getCurrentAmmoCount(var1) <= 0) {
                     return;
                  }

                  Identifier var6 = var5.getGunId(var1);
                  CommonGunIndex var7 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var6).orElse(null);
                  if (!MagData.supported(var6, var7)) {
                     return;
                  }

                  GunData var8 = var7.getGunData();
                  int var9 = AttachmentDataUtils.getMagExtendLevel(var1, var8);
                  int var10 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var8);
                  if (var10 <= 0 || var10 > 4096 || var10 != MagData.cap(var8, var9)) {
                     return;
                  }

                  int var11 = reservation(var1);
                  if (var11 != 0) {
                     if (var11 == 1 && reservedMatches(var1, var8, var10, var9)) {
                        clearReservation(var1);
                     }

                     FED.put(var2, var2.reloadTimestamp);
                     return;
                  }

                  MagData var12 = new MagData(var6, var8.getAmmoId(), var5.getGunDisplayId(var1), var10, var9, 0);
                  Inventory var13 = var4.getInventory();
                  int var14 = -1;
                  boolean var15 = !IGunOperator.fromLivingEntity(var0).needCheckAmmo();
                  if (!var15) {
                     for (int var16 = 0; var16 < Math.min(36, var13.getContainerSize()); var16++) {
                        MagData var17 = MagData.read(var13.getItem(var16));
                        if (var17 != null
                           && var17.rounds() == 0
                           && var17.gun().equals(var6)
                           && var17.ammo().equals(var8.getAmmoId())
                           && var17.capacity() == var10
                           && var17.variant() == var9) {
                           var14 = var16;
                           break;
                        }
                     }

                     if (var14 < 0) {
                        return;
                     }
                  }

                  FED.put(var2, var2.reloadTimestamp);
                  if (var14 >= 0) {
                     ItemStack var20 = var13.getItem(var14);
                     var13.setItem(var14, ItemStack.EMPTY);

                     try {
                        if (!drop(var4, var12.stack())) {
                           var13.setItem(var14, var20);
                        }
                     } catch (RuntimeException | LinkageError var18) {
                        var13.setItem(var14, var20);
                     }
                  } else {
                     drop(var4, var12.stack());
                  }

                  var13.setChanged();
               } catch (RuntimeException | LinkageError var19) {
                  System.err.println("[TaCZ Overhaul] empty reload fallback: " + var19);
               }
            }
         }
      }
   }

   public static Integer feed(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (StrictMagRev146.strict(var0, var1)) {
         return StrictMagRev146.reservedOnly(var0, var1, var2, var3);
      } else if (!ExtrasRev104.magazine()) {
         return null;
      } else {
         Integer var10000 = MagControls.feed(var0, var1, var2, var3);
         if (var10000 != null) {
            return var10000;
         } else if (!(
            var0 instanceof Player var4 && !var4.level().isClientSide() && var2 != null && var3 > 0 && IGunOperator.fromLivingEntity(var0).needCheckAmmo()
         )) {
            return null;
         } else {
            if (var2.reloadStateType != StateType.EMPTY_RELOAD_FEEDING
               && var2.reloadStateType != StateType.TACTICAL_RELOAD_FEEDING
               && var2.reloadStateType != StateType.EMPTY_RELOAD_FINISHING
               && var2.reloadStateType != StateType.TACTICAL_RELOAD_FINISHING) {
               return null;
            }

            if (Objects.equals(FED.get(var2), var2.reloadTimestamp)) {
               return 0;
            }

            int var5 = reservation(var1);
            if (var5 != 0) {
               if (var5 > 1 && hasReservedAmmo(var1)) {
                  IGun var13 = IGun.getIGunOrNull(var1);
                  CommonGunIndex var14 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var13.getGunId(var1)).orElse(null);
                  int var15 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var14.getGunData());
                  if (var3 == var15 - var13.getCurrentAmmoCount(var1)) {
                     var13.setCurrentAmmoCount(var1, var5 - 1);
                     clearReservation(var1);
                     FED.put(var2, var2.reloadTimestamp);
                     var4.getInventory().setChanged();
                     return 0;
                  }
               }

               return null;
            } else {
               NativeMagazines.Candidate var6 = candidate(var0, var1);
               if (var6 != null && var3 == var6.old.capacity() - var6.old.rounds()) {
                  Inventory var7 = var4.getInventory();
                  ItemStack var8 = var6.old.stack();
                  ItemStack var9 = ReloadEscrowRev16.readSlot(var7, var6.slot);
                  CreativeAmmoRev10.retainSource(var7, var6.slot, var8, var4);

                  try {
                     var6.gun.setCurrentAmmoCount(var1, var6.mag.rounds());
                  } catch (RuntimeException | LinkageError var12) {
                     CreativeAmmoRev10.retainSource(var7, var6.slot, var9, var4);
                     throw var12;
                  }

                  FED.put(var2, var2.reloadTimestamp);
                  if (var6.old.rounds() == 0) {
                     try {
                        if (drop(var4, var8)) {
                           CreativeAmmoRev10.retainSource(var7, var6.slot, ItemStack.EMPTY, var4);
                        }
                     } catch (RuntimeException | LinkageError var11) {
                        System.err.println("[TaCZ Overhaul] magazine drop failed; retained in inventory: " + var11);
                     }
                  }

                  var7.setChanged();
                  return 0;
               } else {
                  return null;
               }
            }
         }
      }
   }

   public static boolean drop(Player var0, ItemStack var1) {
      Boolean var10000 = ReloadEscrowRev16.routeDrop(var0, var1);
      return var10000 != null ? var10000 : spawnDropRev18(var0, var1);
   }

   private static boolean isColtPythonV9(ItemStack var0) {
      IGun var1 = IGun.getIGunOrNull(var0);
      return var1 == null ? false : "classicr:colt_python".equals(String.valueOf(var1.getGunId(var0)));
   }

   private static boolean isEarlyEjectStateV9(ShooterDataHolder var0, ItemStack var1) {
      StateType var2 = var0.reloadStateType;
      if (var2 == StateType.EMPTY_RELOAD_FEEDING) {
         return true;
      } else {
         return var2 == StateType.TACTICAL_RELOAD_FEEDING ? isColtPythonV9(var1) : false;
      }
   }

   private static boolean isCompletedEjectStateV9(ShooterDataHolder var0, ItemStack var1) {
      StateType var2 = var0.reloadStateType;
      if (var2 == StateType.EMPTY_RELOAD_FEEDING || var2 == StateType.EMPTY_RELOAD_FINISHING) {
         return true;
      } else {
         return var2 != StateType.TACTICAL_RELOAD_FEEDING && var2 != StateType.TACTICAL_RELOAD_FINISHING ? false : isColtPythonV9(var1);
      }
   }

   private static GunData checkGunDataV9(CommonGunIndex var0, ItemStack var1) {
      GunData var2 = var0.getGunData();
      return !defaultScript(var2) && !isColtPythonV9(var1) ? null : var2;
   }

   private record Candidate(int slot, MagData mag, MagData old, IGun gun) {
   }
}
