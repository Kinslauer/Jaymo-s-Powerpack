package vn.taczdof.rev175.mixin;

import vn.taczdof.port.StackTag;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.tacz.guns.util.AttachmentDataUtils", remap = false)
public abstract class PhysicalMagazineLevelMixin {
   @Inject(method = "getMagExtendLevel", at = @At("HEAD"), cancellable = true, remap = false)
   private static void physicalMagazineLevel(ItemStack var0, GunData var1, CallbackInfoReturnable<Integer> var2) {
      CompoundTag var3 = StackTag.get(var0);
      if (var3 != null && var3.contains("OverhaulLoadedMagLevel180")) {
         int var4 = var3.getIntOr("OverhaulLoadedMagLevel180", 0);
         int[] var5 = var1.getExtendedMagAmmoAmount();
         if (var4 == 0 || var4 > 0 && var5 != null && var4 <= var5.length && var5[var4 - 1] > 0) {
            var2.setReturnValue(var4);
         }
      }
   }
}
