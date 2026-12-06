package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class MagVisualRev191 {
   public static final String LOADED = "OverhaulLoadedMagLevel180";

   public static boolean valid(int var0) {
      return var0 >= 0 && var0 <= 3;
   }

   public static int installed(ItemStack var0, int var1) {
      if (ExtrasRev104.magazine() && var0 != null) {
         CompoundTag var2 = StackTag.get(var0);
         if (var2 != null && var2.contains("OverhaulLoadedMagLevel180")) {
            int var3 = var2.getIntOr("OverhaulLoadedMagLevel180", 0);
            return valid(var3) ? var3 : var1;
         } else {
            return var1;
         }
      } else {
         return var1;
      }
   }
}
