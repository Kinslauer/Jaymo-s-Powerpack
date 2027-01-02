package com.wope.armorrebalance.core.mixin.client;

import com.wope.armorrebalance.core.client.Hands;
import com.wope.armorrebalance.core.skill.client.Shows;
import com.wope.darkscythe.world.client.Rides;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The eye feels what the body does, and stands back from the giant. */
@Mixin(Camera.class)
abstract class CameraMixin {
   @Shadow
   private boolean detached;
   @Shadow
   private float xRot;
   @Shadow
   private float yRot;

   @Shadow
   public abstract Vec3 position();

   @Shadow
   protected abstract void move(float ahead, float up, float aside);

   @Shadow
   protected abstract void setRotation(float yRot, float xRot);

   @Shadow
   protected abstract void setPosition(double x, double y, double z);

   @Shadow
   private float getMaxZoom(float far) {
      return 0.0F;
   }

   @Inject(method = "alignWithEntity", at = @At("TAIL"))
   private void darkscythe$feels(float pt, CallbackInfo ci) {
      if (this.detached) {
         float far = Rides.farther(pt);
         if (far > 0.0F) {
            this.move(-this.getMaxZoom(far), 0.0F, 0.0F);
         }
      }

      float[] own = this.detached ? null : Hands.feels(pt);
      Shows.Angles shakes = Shows.camera(pt);
      float pitch = (own == null ? 0.0F : own[0]) + (shakes == null ? 0.0F : shakes.pitch());
      float yaw = (own == null ? 0.0F : own[1]) + (shakes == null ? 0.0F : shakes.yaw());
      if (pitch != 0.0F || yaw != 0.0F) {
         this.setRotation(this.yRot + yaw, this.xRot + pitch);
      }

      if (own != null && own[2] > 0.0F) {
         Vec3 at = this.position();
         this.setPosition(at.x, at.y - own[2], at.z);
      }
   }
}
