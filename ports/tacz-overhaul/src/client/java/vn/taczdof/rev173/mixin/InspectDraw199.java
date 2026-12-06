package vn.taczdof.rev173.mixin;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.InspectGuard199;

@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerDraw", remap = false, priority = 2200)
public abstract class InspectDraw199 {
   @Inject(method = "draw(Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), remap = false, require = 0)
   private void overhaul199$draw(ItemStack var1, CallbackInfo var2) {
      InspectGuard199.switched();
   }
}
