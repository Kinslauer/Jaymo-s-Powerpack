package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.util.AttachmentDataUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class StrictMagRev146 {
   public static boolean requires(ItemStack var0) {
      if (ExtrasRev104.magazine() && var0 != null) {
         try {
            IGun var1 = IGun.getIGunOrNull(var0);
            if (var1 != null && var1.getGunId(var0) != null) {
               Identifier var2 = var1.getGunId(var0);
               CommonGunIndex var3 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var2).orElse(null);
               return var3 != null && MagData.supported(var2, var3);
            } else {
               return false;
            }
         } catch (RuntimeException | LinkageError var4) {
            return MagControls.selectable(var0);
         }
      } else {
         return false;
      }
   }

   public static boolean strict(LivingEntity var0, ItemStack var1) {
      return var0 instanceof Player && requires(var1);
   }

   public static boolean strictSurvival(LivingEntity var0, ItemStack var1) {
      return strict(var0, var1) && !CreativeAmmoRev10.creative(var0);
   }

   public static boolean startAllowed(LivingEntity var0, ItemStack var1) {
      if (!strictSurvival(var0, var1)) {
         return true;
      }

      try {
         return !MagControls.slots((Player)var0, var1).isEmpty();
      } catch (RuntimeException | LinkageError var3) {
         return false;
      }
   }

   public static Boolean availability(Boolean var0, LivingEntity var1, ItemStack var2) {
      if (!strict(var1, var2)) {
         return var0;
      } else if (CreativeAmmoRev10.creative(var1)) {
         Boolean var3 = ReloadEscrowRev16.reservedAvailable(var1, var2);
         return var3 != null ? var3 : Boolean.TRUE;
      } else {
         return var0 != null ? var0 : startAllowed(var1, var2);
      }
   }

   public static boolean blockEmpty(boolean var0, Player var1, ItemStack var2) {
      return strict(var1, var2) ? !CreativeAmmoRev10.creative(var1) : var0;
   }

   public static Integer reservedOnly(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      Integer var4 = ReloadEscrowRev16.feedReserved(var0, var1, var2, var3);
      if (var4 != null) {
         return var4;
      }

      if (strict(var0, var1) && CreativeAmmoRev10.creative(var0)) {
         virtualReload(var0, var1, var2, var3);
      }

      return 0;
   }

   private static void virtualReload(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3) {
      if (var0 instanceof Player var4 && var3 > 0 && var2 != null) {
         try {
            if (var4.level().isClientSide()
               || var2.reloadStateType == null
               || !var2.reloadStateType.isReloading()
               || var2.currentGunItem == null
               || var2.currentGunItem.get() != var1
               || var4.getMainHandItem() != var1) {
               return;
            }

            IGun var5 = IGun.getIGunOrNull(var1);
            if (var5 == null) {
               return;
            }

            CommonGunIndex var6 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var5.getGunId(var1)).orElse(null);
            if (var6 == null || var6.getGunData() == null) {
               return;
            }

            int var7 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var6.getGunData());
            if (var7 <= 0 || var7 > 4096) {
               return;
            }

            var5.setCurrentAmmoCount(var1, var7);
            StackTag.putInt(var1, "OverhaulMagazineRemoved", 0);
            StackTag.putInt(var1, "OverhaulReservedMagazine", 0);
            var4.getInventory().setChanged();
         } catch (RuntimeException | LinkageError var8) {
         }
      }
   }
}
