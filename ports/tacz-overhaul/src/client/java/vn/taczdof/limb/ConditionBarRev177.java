package vn.taczdof.limb;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** Draws a worn gun's condition as three small pips under its icon, in the hotbar and in inventory slots. */
public final class ConditionBarRev177 {
   private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);

   public static void begin(boolean var0) {
      ACTIVE.set(var0);
   }

   public static void end() {
      ACTIVE.remove();
   }

   public static int tier(int var0) {
      return ConditionMathRev172.tier(var0);
   }

   public static int color(int var0) {
      return ConditionMathRev172.color(var0);
   }

   public static void draw(GuiGraphicsExtractor var0, ItemStack var1, int var2, int var3) {
      if (ACTIVE.get() && GunRepairRev174.managed(var1)) {
         paint(var0, var2, var3, WeaponConditionRev172.wear(var1));
      }
   }

   static int fill(int var0, int var1) {
      int var2 = 10000 - ConditionMathRev172.clamp(var0);
      int var3 = var1 == 0 ? 0 : (var1 == 1 ? 5000 : 8000);
      int var4 = var1 == 0 ? 5000 : (var1 == 1 ? 8000 : 10000);
      return var2 >= var3 && var2 != 0 ? Math.max(1, Math.min(3, (3 * (var2 - var3) + var4 - var3 - 1) / (var4 - var3))) : 0;
   }

   static void paint(GuiGraphicsExtractor var0, int var1, int var2, int var3) {
      int var4 = 0xFF000000 | color(var3);

      for (int var5 = 0; var5 < 3; var5++) {
         int var6 = var1 + 3 + var5 * 4;
         var0.fill(var6, var2 + 13, var6 + 3, var2 + 15, -15197158);
         int var7 = fill(var3, var5);
         if (var7 > 0) {
            var0.fill(var6, var2 + 13, var6 + var7, var2 + 14, var4);
         }
      }
   }
}
