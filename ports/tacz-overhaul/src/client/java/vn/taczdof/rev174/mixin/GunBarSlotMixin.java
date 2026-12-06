package vn.taczdof.rev174.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.ConditionBarRev177;

@Mixin(AbstractContainerScreen.class)
public abstract class GunBarSlotMixin {
   @Inject(method = "extractSlot", at = @At("HEAD"))
   private void overhaul177$begin(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
      ConditionBarRev177.begin(true);
   }

   @Inject(method = "extractSlot", at = @At("RETURN"))
   private void overhaul177$end(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
      ConditionBarRev177.end();
   }
}
