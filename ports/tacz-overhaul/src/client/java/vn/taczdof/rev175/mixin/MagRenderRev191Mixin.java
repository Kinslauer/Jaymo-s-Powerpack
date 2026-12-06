package vn.taczdof.rev175.mixin;

import com.tacz.guns.client.model.bedrock.BedrockPart;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.mag.ClientMagVisualRev191;

@Mixin(targets = "com.tacz.guns.client.model.BedrockGunModel", remap = false)
public abstract class MagRenderRev191Mixin {
   @Shadow(remap = false)
   private ItemStack currentGunItem;
   @Shadow(remap = false)
   private int currentExtendMagLevel;

   @Inject(method = "extendedMagHiddenRender", at = @At("HEAD"), cancellable = true, remap = false)
   private void overhaul191$physicalMagazine(BedrockPart var1, int var2, CallbackInfoReturnable var3) {
      var1.visible = ClientMagVisualRev191.modelLevel(this.currentGunItem, this.currentExtendMagLevel) == var2;
      var3.setReturnValue(null);
   }

   @Inject(method = "renderAdditionalMagazine", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
   private void overhaul192$oldAdditional(BedrockPart var1, CallbackInfoReturnable var2) {
      var2.setReturnValue(ClientMagVisualRev191.wrapAdditional(var2.getReturnValue(), this, var1, this.currentGunItem));
   }
}
