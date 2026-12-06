package vn.taczdof.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.IdleLensGlass;
import vn.taczdof.LensTimingRev48;
import vn.taczdof.LowOpticsRev59;
import vn.taczdof.NativeLensPip;
import vn.taczdof.PipDrawBridge;
import vn.taczdof.ScopeAimRev20;

@Mixin(targets = "com.tacz.guns.client.model.BedrockAttachmentModel", remap = false)
public abstract class BedrockAttachmentMixin {
   @Inject(method = "renderOcularAndDivision", at = @At("HEAD"), remap = false, require = 0)
   private void taczscope$ocularEntry(
      PoseStack var1, ItemDisplayContext var2, RenderType var3, int var4, int var5, boolean var6, MultiBufferSource var7, CallbackInfo var8
   ) {
      ScopeAimRev20.capture(this, var1, var2, var6);
      NativeLensPip.noteOcularPath();
   }

   @Inject(
      method = "renderOcularAndDivision",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;colorMask(ZZZZ)V", ordinal = 1, shift = Shift.AFTER),
      remap = false,
      require = 0
   )
   private void taczscope$paintNativeLensOnColor(
      PoseStack var1, ItemDisplayContext var2, RenderType var3, int var4, int var5, boolean var6, MultiBufferSource var7, CallbackInfo var8
   ) {
      PipDrawBridge.render();
   }

   @Inject(method = "renderOcularAndDivision", at = @At("RETURN"), remap = false, require = 0)
   private void taczscope$idleGlass(
      PoseStack var1, ItemDisplayContext var2, RenderType var3, int var4, int var5, boolean var6, MultiBufferSource var7, CallbackInfo var8
   ) {
      IdleLensGlass.draw(var2);
   }

   @Inject(
      method = {
            "renderScopeAccelerated(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IILnet/minecraft/client/renderer/MultiBufferSource;)V",
            "renderBothAccelerated(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IILnet/minecraft/client/renderer/MultiBufferSource;)V"
      },
      at = @At(value = "HEAD", remap = false),
      remap = false,
      require = 0
   )
   private void overhaul20$scopeCenter(PoseStack var1, ItemDisplayContext var2, RenderType var3, int var4, int var5, MultiBufferSource var6, CallbackInfo var7) {
      ScopeAimRev20.capture(this, var1, var2, true);
   }

   @Redirect(
      method = "renderOcularAndDivision",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/api/client/gameplay/IClientPlayerGunOperator;getClientAimingProgress(F)F"),
      remap = false,
      require = 0
   )
   private float overhaul$earlyApertureRev48(IClientPlayerGunOperator var1, float var2) {
      return LensTimingRev48.aperture(var1.getClientAimingProgress(var2));
   }

   @Inject(method = "renderDivisionOnly", at = @At("HEAD"), remap = false, require = 0)
   private void overhaul$lowSightRev59(PoseStack var1, ItemDisplayContext var2, RenderType var3, int var4, int var5, MultiBufferSource var6, CallbackInfo var7) {
      LowOpticsRev59.drawSight(this, var1, var2);
   }
}
