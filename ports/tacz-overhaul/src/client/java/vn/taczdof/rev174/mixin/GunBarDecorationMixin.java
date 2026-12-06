package vn.taczdof.rev174.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.ConditionBarRev177;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GunBarDecorationMixin {
   @Inject(
      method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
      at = @At("RETURN")
   )
   private void overhaul177$draw(Font font, ItemStack stack, int x, int y, String countText, CallbackInfo ci) {
      ConditionBarRev177.draw((GuiGraphicsExtractor)(Object)this, stack, x, y);
   }
}
