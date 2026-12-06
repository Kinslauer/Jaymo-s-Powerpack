package vn.taczdof.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.resource.GunDisplayInstance;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.FreeAim;
import vn.taczdof.SprintVisual;

/** Turns the first-person gun by the free-aim offset, and adds the sprint bob, before TaCZ draws it. */
@Mixin(targets = "com.tacz.guns.client.renderer.item.GunItemRendererWrapper", remap = false)
public abstract class FreeAimRenderMixin {
   @Inject(
      method = "lambda$renderFirstPerson$0",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = Shift.AFTER, ordinal = 0),
      require = 0,
      remap = false
   )
   private void overhaul$freeAim(
      ItemStack stack, LocalPlayer player, float partialTick, PoseStack poseStack, ItemDisplayContext context, int light, GunDisplayInstance display, CallbackInfo ci
   ) {
      FreeAim.apply(player, stack, poseStack, partialTick);
      SprintVisual.bob(player, poseStack);
   }
}
