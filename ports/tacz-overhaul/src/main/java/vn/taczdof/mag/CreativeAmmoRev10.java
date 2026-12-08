package vn.taczdof.mag;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class CreativeAmmoRev10 {
   public static boolean creative(LivingEntity var0) {
      return var0 instanceof Player ? ((Player)var0).isCreative() : false;
   }

   public static void retainSource(Inventory var0, int var1, ItemStack var2, Player var3) {
      if (!ReloadEscrowRev16.writeSlot(var0, var1, var2, var3)) {
         if (!creative(var3)) {
            var0.setItem(var1, var2);
         }
      }
   }

   public static void shrink(ItemStack var0, int var1, Player var2) {
      if (!creative(var2)) {
         var0.shrink(var1);
      }
   }

   public static int fillStep(MagData var0, ItemStack var1, Player var2) {
      return creative(var2) && var0.isClip() ? Math.max(var0.capacity() - var0.rounds(), 0) : MagData.clipFillStep1511(var0, var1);
   }

   public static ItemStack takeOne(Slot var0, int var1, int var2, Player var3) {
      if (creative(var3)) {
         ItemStack var10000 = var0.getItem().copy();
         var10000.setCount(1);
         return var10000;
      } else {
         return var0.safeTake(var1, var2, var3);
      }
   }
}
