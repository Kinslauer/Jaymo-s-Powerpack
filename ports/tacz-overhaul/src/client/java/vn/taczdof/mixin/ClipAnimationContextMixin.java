package vn.taczdof.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.ClientMagVisualRev191;
import vn.taczdof.mag.ClipReload;

@Mixin(targets = "com.tacz.guns.client.animation.statemachine.GunAnimationStateContext", remap = false)
public abstract class ClipAnimationContextMixin {
   @Shadow(remap = false)
   private ItemStack currentGunItem;

   public boolean overhaulHasClip() {
      return ClipReload.available(Minecraft.getInstance().player, this.currentGunItem);
   }

   @Inject(method = "getMagExtentLevel", at = @At("RETURN"), cancellable = true, remap = false)
   private void overhaul191$reloadVisualLevel(CallbackInfoReturnable var1) {
      var1.setReturnValue(ClientMagVisualRev191.level(this.currentGunItem, (Integer)var1.getReturnValue()));
   }
}
