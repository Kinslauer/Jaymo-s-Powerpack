package vn.taczdof.rev173.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.CompatibilityHighlight182;

@Mixin(GuiGraphicsExtractor.class)
public abstract class HighlightItem182 {
   @Inject(
      method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
      at = @At("HEAD"),
      require = 0
   )
   private void overhaul182$icon(LivingEntity owner, Level level, ItemStack stack, int x, int y, int seed, CallbackInfo ci) {
      CompatibilityHighlight182.icon((GuiGraphicsExtractor)(Object)this, stack, x, y);
   }
}
