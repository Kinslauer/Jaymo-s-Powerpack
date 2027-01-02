package com.wope.armorrebalance.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.client.Dress;
import com.wope.armorrebalance.core.client.Marks;
import com.wope.armorrebalance.core.client.Stood;
import com.wope.darkscythe.DeathShows;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
   @Unique
   private static final String DARKSCYTHE$SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

   @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
   private void darkscythe$who(LivingEntity e, LivingEntityRenderState state, float pt, CallbackInfo ci) {
      boolean buried = DeathShows.buried(e);
      Stood.put(e, state, pt, buried || e instanceof Player || Marks.knows(e) || Dress.worn(e));
      if (buried) {
         // pulled under by the hands, not fallen over
         state.deathTime = 0.0F;
      }
   }

   @Inject(method = DARKSCYTHE$SUBMIT, at = @At("HEAD"), cancellable = true)
   private void darkscythe$shade(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera, CallbackInfo ci) {
      Stood s = Stood.of(state);
      if (s != null && s.who() instanceof Player p && !p.isInvisible() && DeathShows.body(p, s.pt(), pose, out, state.lightCoords)) {
         ci.cancel();
      }
   }

   @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("HEAD"))
   private void darkscythe$reels(LivingEntityRenderState state, PoseStack pose, float yaw, float scale, CallbackInfo ci) {
      Stood s = Stood.of(state);
      if (s != null) {
         float deep = DeathShows.sinks(s.who(), s.pt());
         if (deep > 0.0F) {
            pose.translate(0.0F, -deep / Math.max(0.01F, scale), 0.0F);
         }

         Marks.bends(s.who(), pose, s.pt());
      }
   }
}
