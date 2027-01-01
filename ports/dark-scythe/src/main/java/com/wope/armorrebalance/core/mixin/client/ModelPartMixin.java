package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wope.armorrebalance.core.client.Bend;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A limb that is bent is drawn in two halves. Early, because other mods draw straight limbs their own faster way. */
@Mixin(value = ModelPart.class, priority = 700)
abstract class ModelPartMixin implements Bend.Limb {
   @Unique
   private float darkscythe$angle;
   @Unique
   private float darkscythe$at;

   @Override
   public float darkscythe$bend() {
      return this.darkscythe$angle;
   }

   @Override
   public float darkscythe$joint() {
      return this.darkscythe$at;
   }

   @Override
   public void darkscythe$bend(float angle, float joint) {
      this.darkscythe$angle = angle;
      this.darkscythe$at = joint;
   }

   @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V", at = @At("HEAD"), cancellable = true)
   private void darkscythe$bends(PoseStack pose, VertexConsumer vc, int light, int overlay, int colour, CallbackInfo ci) {
      if (this.darkscythe$angle != 0.0F) {
         ci.cancel();
         Bend.render((ModelPart)(Object)this, pose, vc, light, overlay, colour, this.darkscythe$angle, this.darkscythe$at);
      }
   }
}
