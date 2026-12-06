package vn.taczdof;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ViewportEvent.ComputeFov;

public final class EyeReliefRev114 {
   private static final long DURATION = 180000000L;
   private static final double FAR = 0.125;
   private static LocalPlayer owner;
   private static boolean far;
   private static double from;
   private static long started;

   private EyeReliefRev114() {
   }

   static double smooth(double var0) {
      var0 = Math.max(0.0, Math.min(1.0, var0));
      return var0 * var0 * (3.0 - 2.0 * var0);
   }

   static double sample(double var0, double var2, long var4) {
      return var0 + (var2 - var0) * smooth(var4 / 1.8E8);
   }

   private static double value(long var0) {
      return sample(from, far ? 0.125 : 0.0, var0 - started);
   }

   private static void resetIfNew(LocalPlayer var0) {
      if (owner != var0) {
         owner = var0;
         far = false;
         from = 0.0;
         started = System.nanoTime();
      }
   }

   private static boolean scoped(ItemStack var0) {
      return var0 != null && var0.getItem() instanceof IGun var1 && !ScopeEligibility.scopeName(var1, var0).isEmpty();
   }

   private static boolean firstPerson(Minecraft var0) {
      return var0 != null && var0.player != null && !var0.player.isSpectator() && var0.screen == null && var0.options.getCameraType().isFirstPerson();
   }

   public static boolean pipEnabled() {
      try {
         return DofSettings.get(Minecraft.getInstance().gameDirectory).fakePipEnabled;
      } catch (RuntimeException | LinkageError var1) {
         return false;
      }
   }

   public static boolean toggle() {
      try {
         Minecraft var0 = Minecraft.getInstance();
         if (pipEnabled() && firstPerson(var0) && scoped(var0.player.getMainHandItem())) {
            LocalPlayer var1 = var0.player;
            if (!IClientPlayerGunOperator.fromLocalPlayer(var1).isAim()) {
               return false;
            }

            resetIfNew(var1);
            long var2 = System.nanoTime();
            from = value(var2);
            far = !far;
            started = var2;
            return true;
         } else {
            return false;
         }
      } catch (RuntimeException | LinkageError var4) {
         return false;
      }
   }

   public static void apply(LocalPlayer var0, ItemStack var1, PoseStack var2, float var3) {
      try {
         Minecraft var4 = Minecraft.getInstance();
         if (!pipEnabled() || !firstPerson(var4) || var4.player != var0 || !scoped(var1)) {
            return;
         }

         resetIfNew(var0);
         float var5 = IClientPlayerGunOperator.fromLocalPlayer(var0).getClientAimingProgress(var3);
         if (!Float.isFinite(var5) || var5 <= 0.0F) {
            return;
         }

         double var6 = value(System.nanoTime()) * smooth(var5);
         if (var6 > 0.0) {
            var2.translate(0.0, 0.0, -var6);
         }
      } catch (RuntimeException | LinkageError var8) {
      }
   }

   public static boolean suppressWorldFov(ComputeFov var0) {
      try {
         if (!var0.usedConfiguredFov()) {
            return false;
         } else {
            Minecraft var1 = Minecraft.getInstance();
            if (firstPerson(var1) && scoped(var1.player.getMainHandItem())) {
               DofSettings var2 = DofSettings.get(var1.gameDirectory);
               return var2.fakePipEnabled && var2.unzoomOutside && !NativeLensPip.failed() && WarfieldPipBridge.allowOuter();
            } else {
               return false;
            }
         }
      } catch (RuntimeException | LinkageError var3) {
         return false;
      }
   }
}
