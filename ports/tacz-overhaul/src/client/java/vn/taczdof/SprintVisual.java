package vn.taczdof;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import vn.taczdof.extras.ExtraOptions;

public final class SprintVisual {
   private static long last;
   private static LocalPlayer owner;

   public static void shot(LivingEntity var0) {
      LocalPlayer var1 = Minecraft.getInstance().player;
      if (var1 != null && var1 == var0) {
         owner = var1;
         last = System.nanoTime();
      }
   }

   private static boolean active(LocalPlayer var0) {
      return var0 != null
         && var0 == owner
         && var0.isSprinting()
         && System.nanoTime() - last < 420000000L
         && ExtraOptions.active()
         && ExtraOptions.enabled("shootWhileSprinting");
   }

   public static String input(String var0) {
      return "run".equals(var0) && active(Minecraft.getInstance().player) ? "walk" : var0;
   }

   public static void bob(LocalPlayer var0, PoseStack var1) {
      if (active(var0)) {
         double var2 = System.nanoTime() % 2000000000L * 1.0E-9 * Math.PI * 7.0;
         var1.translate(Math.sin(var2) * 0.012, Math.cos(var2 * 2.0) * 0.008, 0.0);
      }
   }
}
