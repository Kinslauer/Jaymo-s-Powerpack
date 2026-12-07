package vn.taczdof.rev174.mixin;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.limb.GunRepairRev174;

/** A worn gun shows its condition as three pips (ConditionBarRev177) instead of the vanilla durability bar. */
@Mixin(value = ItemStack.class, priority = 1200)
public abstract class GunItemBarMixin {
   @Inject(method = "isBarVisible", at = @At("HEAD"), cancellable = true)
   private void overhaul174$visible(CallbackInfoReturnable<Boolean> cir) {
      if (GunRepairRev174.managed((ItemStack)(Object)this)) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = "getBarWidth", at = @At("HEAD"), cancellable = true)
   private void overhaul174$width(CallbackInfoReturnable<Integer> cir) {
      ItemStack stack = (ItemStack)(Object)this;
      if (GunRepairRev174.managed(stack)) {
         cir.setReturnValue(GunRepairRev174.barWidth(stack));
      }
   }

   @Inject(method = "getBarColor", at = @At("HEAD"), cancellable = true)
   private void overhaul174$color(CallbackInfoReturnable<Integer> cir) {
      ItemStack stack = (ItemStack)(Object)this;
      if (GunRepairRev174.managed(stack)) {
         cir.setReturnValue(GunRepairRev174.barColor(stack));
      }
   }
}
