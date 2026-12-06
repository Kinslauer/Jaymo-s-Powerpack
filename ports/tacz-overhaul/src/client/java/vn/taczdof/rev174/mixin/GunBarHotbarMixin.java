package vn.taczdof.rev174.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.limb.ConditionBarRev177;

@Mixin(Hud.class)
public abstract class GunBarHotbarMixin {
   @Inject(method = "extractSlot", at = @At("HEAD"))
   private void overhaul177$begin(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker delta, Player player, ItemStack stack, int seed, CallbackInfo ci) {
      ConditionBarRev177.begin(true);
   }

   @Inject(method = "extractSlot", at = @At("RETURN"))
   private void overhaul177$end(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker delta, Player player, ItemStack stack, int seed, CallbackInfo ci) {
      ConditionBarRev177.end();
   }
}
