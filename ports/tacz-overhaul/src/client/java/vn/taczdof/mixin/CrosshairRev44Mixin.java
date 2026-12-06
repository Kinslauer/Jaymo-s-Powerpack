package vn.taczdof.mixin;

import com.mojang.blaze3d.platform.Window;
import com.tacz.guns.client.compat.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.ExtrasRev104;

/** Hides TaCZ's gun crosshair (hit markers stay) when the Extras screen says so. */
@Mixin(targets = "com.tacz.guns.client.event.RenderCrosshairEvent", remap = false)
public abstract class CrosshairRev44Mixin {
   @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private static void overhaul$hideCrosshair(GuiGraphics graphics, Window window, LocalPlayer player, ItemStack stack, float partialTick, CallbackInfo ci) {
      if (ExtrasRev104.hideCrosshair()) {
         ci.cancel();
      }
   }
}
