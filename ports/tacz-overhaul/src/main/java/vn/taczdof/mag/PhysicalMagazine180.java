package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import net.minecraft.world.item.ItemStack;

public final class PhysicalMagazine180 {
   static boolean fits(MagData var0, MagData var1) {
      return var0.capacity() > 0
         && var0.capacity() <= 4096
         && var0.rounds() <= var0.capacity()
         && (var1.rounds() < var1.capacity() || var0.variant() != var1.variant());
   }

   static void install(ItemStack var0, MagData var1) {
      StackTag.putInt(var0, "OverhaulLoadedMagLevel180", var1.variant());
   }
}
