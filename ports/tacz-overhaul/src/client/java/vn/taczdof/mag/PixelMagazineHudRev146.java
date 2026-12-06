package vn.taczdof.mag;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class PixelMagazineHudRev146 {
   private static void box(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      if (var3 > 0 && var4 > 0) {
         var0.fill(var1, var2, var1 + var3, var2 + var4, var5);
      }
   }

   public static void panel(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = var5 >>> 24;
      boolean var7 = var6 >= 100;
      box(var0, var1 + 1, var2, var3 - 2, var4, -15329525);
      box(var0, var1, var2 + 1, var3, var4 - 2, -15329525);
      box(var0, var1 + 1, var2 + 1, var3 - 2, var4 - 2, var7 ? -11452104 : -13421268);
      box(var0, var1 + 2, var2 + 1, var3 - 4, 1, var7 ? -6502 : -9348273);
      box(var0, var1 + 1, var2 + 2, 1, var4 - 4, var7 ? -1590215 : -9348273);
      box(var0, var1 + var3 - 2, var2 + 2, 1, var4 - 4, var7 ? -6393063 : -13294050);
      box(var0, var1 + 2, var2 + var4 - 2, var3 - 4, 1, -16185594);
      box(var0, var1 + 2, var2 + 2, var3 - 4, var4 - 4, var7 ? -13291226 : -14079709);
   }

   public static void barBackground(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      box(var0, var1 - 1, var2 - 2, var3 + 2, 5, -15329525);

      for (byte var6 = 0; var6 < var3; var6 += 5) {
         int var7 = Math.min(4, var3 - var6);
         box(var0, var1 + var6, var2 - 1, var7, 3, -11452104);
         box(var0, var1 + var6, var2 - 1, var7, 1, -13294050);
         box(var0, var1 + var6, var2 + 1, var7, 1, -9348273);
      }
   }

   public static void barFill(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      boolean var6 = var5 == -1528201;
      int var7 = var6 ? -1467804 : -6502;
      int var8 = var6 ? -4630738 : -1590215;
      int var9 = var6 ? -8834021 : -6393063;

      for (byte var10 = 0; var10 < var3; var10 += 5) {
         int var11 = Math.min(4, var3 - var10);
         box(var0, var1 + var10, var2 - 1, var11, 1, var7);
         box(var0, var1 + var10, var2, var11, 1, var8);
         box(var0, var1 + var10, var2 + 1, var11, 1, var9);
      }
   }
}
