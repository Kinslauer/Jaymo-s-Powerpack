package vn.taczdof.mag;

import org.joml.Matrix3x2fStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

public final class MagPickerRev60 {
   private static final int W = 34;
   private static final int H = 31;
   private static final int STEP = 42;
   private static final int MAX = 7;
   private static final int WHITE = -788744;
   private static final int MUTED = -4339762;
   private static final int ACCENT = -8593198;
   private static final Map<Integer, Float> lift = new HashMap<>();
   private static long last;
   private static LocalPlayer owner;

   private static void reset() {
      lift.clear();
      last = 0L;
      owner = null;
   }

   private static void fill(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      if (var3 > 0 && var4 > 0) {
         var0.fill(var1, var2, var1 + var3, var2 + var4, var5);
      }
   }

   private static void round(GuiGraphicsExtractor var0, int var1, int var2, int var3, int var4, int var5) {
      PixelMagazineHudRev146.panel(var0, var1, var2, var3, var4, var5);
   }

   private static void text(GuiGraphicsExtractor var0, Minecraft var1, String var2, int var3, int var4, int var5, int var6) {
      int var7 = var1.font.width(var2);
      float var8 = Math.min(1.0F, (float)var6 / Math.max(1, var7));
      Matrix3x2fStack var9 = var0.pose();
      var9.pushMatrix();

      try {
         var9.translate(var3, var4);
         var9.scale(var8, var8);
         var0.text(var1.font, var2, -var7 / 2, 0, var5, true);
      } finally {
         var9.popMatrix();
      }
   }

   private static String trim(Minecraft var0, String var1, int var2) {
      if (var0.font.width(var1) <= var2) {
         return var1;
      }

      String var3 = "...";

      while (!var1.isEmpty() && var0.font.width(var1 + var3) > var2) {
         var1 = var1.substring(0, var1.length() - 1);
      }

      return var1 + var3;
   }

   private static int lerpColor(int var0, int var1, float var2) {
      int var3 = 0;

      for (byte var4 = 0; var4 <= 24; var4 += 8) {
         int var5 = var0 >>> var4 & 0xFF;
         int var6 = var1 >>> var4 & 0xFF;
         var3 |= Math.round(var5 + (var6 - var5) * var2) << var4;
      }

      return var3;
   }

   private static void card(GuiGraphicsExtractor var0, Minecraft var1, LocalPlayer var2, int var3, int var4, int var5, float var6, boolean var7) {
      ItemStack var8 = var2.getInventory().getItem(var3);
      MagData var9 = MagData.read(var8);
      if (var9 != null) {
         Matrix3x2fStack var10 = var0.pose();
         var10.pushMatrix();

         try {
            var10.translate(var4, var5 - 4.0F * var6);
            float var11 = 1.0F + 0.0F * var6;
            var10.scale(var11, var11);
            round(var0, -17, -15, 34, 31, lerpColor(1108021786, -1877991899, var6));
            if (var6 > 0.01F) {
               int var12 = lerpColor(7428943, -6502, var6);
               fill(var0, -14, -15, 28, 1, var12);
               fill(var0, -14, 15, 28, 1, var12);
            }

            var0.item(var8, -8, -13);
            int var19 = var9.rounds();
            int var13 = var9.capacity();
            text(var0, var1, var19 + "/" + var13, 0, 3, lerpColor(-2898003, -1, var6), 30);
            byte var14 = 26;
            PixelMagazineHudRev146.barBackground(var0, -var14 / 2, 13, var14, 2, 2014320156);
            int var15 = Math.round(var14 * Math.max(0.0F, Math.min(1.0F, (float)var19 / Math.max(1, var13))));
            PixelMagazineHudRev146.barFill(var0, -var14 / 2, 13, var15, 2, var19 <= var13 / 4 ? -1528201 : -1590215);
            if (var7) {
               fill(var0, -3, -18, 6, 1, -1590215);
            }

         } finally {
            var10.popMatrix();
         }
      }
   }

   public static void draw(GuiGraphicsExtractor var21, LocalPlayer var1, List<Integer> var2, int var3, boolean var4) {
      if (var4 && var1 != null && var2 != null && !var2.isEmpty() && var3 >= 0 && var3 < var2.size()) {
         if (owner != var1) {
            reset();
            owner = var1;
         }

         long var5 = System.nanoTime();
         float var7 = last == 0L ? 0.016666668F : Math.max(0.0F, Math.min(0.1F, (float)(var5 - last) * 1.0E-9F));
         last = var5;
         float var8 = 1.0F - (float)Math.exp(-18.0F * var7);
         int var9 = (Integer)var2.get(var3);
         lift.keySet().retainAll(var2);

         for (int var11 : var2) {
            float var12 = lift.getOrDefault(var11, 0.0F);
            lift.put(var11, var12 + ((var11 == var9 ? 1.0F : 0.0F) - var12) * var8);
         }

         Minecraft var20 = Minecraft.getInstance();
         int var22 = var20.getWindow().getGuiScaledWidth();
         int var13 = var20.getWindow().getGuiScaledHeight();
         int var14 = Math.max(1, Math.min(var2.size(), Math.min(7, (var22 - 16) / 42)));
         int var15 = Math.max(0, Math.min(var3 - var14 / 2, var2.size() - var14));
         int var16 = Math.max(20, Math.min(var13 / 2 + 44, var13 - 91));
         int var17 = var22 / 2 - (var14 - 1) * 42 / 2;

         for (int var18 = 0; var18 < var14; var18++) {
            if (var15 + var18 != var3) {
               int var19 = (Integer)var2.get(var15 + var18);
               card(var21, var20, var1, var19, var17 + var18 * 42, var16, lift.get(var19), false);
            }
         }

         card(var21, var20, var1, var9, var17 + (var3 - var15) * 42, var16, lift.get(var9), true);
         MagData var23 = MagData.read(var1.getInventory().getItem(var9));
         int var24 = Math.max(24, Math.min(var22 - 12, 214));
         if (var23 != null) {
            text(var21, var20, trim(var20, var23.name(), var24), var22 / 2, var16 + 18, -788744, var24);
         }

         text(var21, var20, "<  " + (var3 + 1) + " / " + var2.size() + "  >   |   Release R", var22 / 2, var16 + 29, -4339762, Math.min(var24, 150));
      } else {
         reset();
      }
   }
}
