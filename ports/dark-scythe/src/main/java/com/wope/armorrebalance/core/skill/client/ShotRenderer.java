package com.wope.armorrebalance.core.skill.client;

import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.skill.Shot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class ShotRenderer extends EntityRenderer<Shot, ShotRenderer.State> {
   private static final Vector3f MIDDLE = new Vector3f(8.0F, 8.0F, 8.0F);
   private static final Vector3f FOOT = new Vector3f(8.0F, 0.0F, 8.0F);

   public ShotRenderer(Context c) {
      super(c);
   }

   @Override
   public ShotRenderer.State createRenderState() {
      return new ShotRenderer.State();
   }

   @Override
   public void extractRenderState(Shot s, ShotRenderer.State state, float pt) {
      super.extractRenderState(s, state, pt);
      state.shot = s;
      state.pt = pt;
   }

   @Override
   public void submit(ShotRenderer.State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
      if (state.shot != null) {
         Buffers b = new Buffers();
         draw(state.shot, state.pt, pose, b, state.lightCoords);
         b.submit(out);
      }

      super.submit(state, pose, out, camera);
   }

   private static void draw(Shot s, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
      Shot.Kind k = s.kind();
      if (s.tickCount >= 1) {
         float size = k.scale * s.size();
         float t = s.tickCount + pt;
         float half = s.getBbHeight() / 2.0F;
         Vec3 at = s.getPosition(pt).add(0.0, half, 0.0);
         Vec3 v = s.getDeltaMovement();
         pose.pushPose();
         pose.translate(0.0F, half, 0.0F);
         if (k.trail > 0.0F && !s.lies()) {
            trail(s, k, pose, buffers, at);
         }

         if (k.halo > 0.0F) {
            Draw.halo(pose, buffers, k.look.main(), k.halo * s.size() * (1.0F + 0.06F * Mth.sin(t * 0.7F)), 0.9F);
         }

         if (!k.mesh.isEmpty()) {
            boolean lies = s.lies();
            if (lies) {
               float land = Math.min(1.0F, (s.lying + pt) / 5.0F);
               float soon = Mth.clamp(1.0F - (k.rest - s.lying - pt) / 16.0F, 0.0F, 1.0F);
               float beat = soon * (0.1F + 0.12F * Mth.sin((s.lying + pt) * (0.9F + soon)));
               pose.translate(0.0F, -half, 0.0F);
               pose.rotateDegrees(Axis.YP, s.getId() * 47 % 360);
               pose.scale(1.0F + 0.22F * (1.0F - land) + beat, 1.0F - 0.28F * (1.0F - land) + beat, 1.0F + 0.22F * (1.0F - land) + beat);
               if (!k.upright) {
                  pose.translate(0.0, 0.06, 0.0);
                  pose.rotateDegrees(Axis.ZP, 90.0F);
               }

               Draw.mesh(
                  pose,
                  buffers,
                  k.mesh,
                  k.upright ? FOOT : MIDDLE,
                  size,
                  (!(soon > 0.0F) || (int)((s.lying + pt) / 2.5F) % 2 != 0) && !k.glows ? light : 15728880
               );
            } else {
               Vec3 way = v.lengthSqr() < 1.0E-5 ? Vec3.directionFromRotation(s.getXRot(), s.getYRot()) : v;
               if (k.points) {
                  Draw.along(pose, way);
                  pose.rotateDegrees(Axis.YP, k.spin * t);
               } else {
                  pose.rotateDegrees(Axis.YP, 180.0F - (float)Math.toDegrees(Math.atan2(-way.x, way.z)));
                  pose.rotateDegrees(Axis.XP, -k.spin * t);
               }

               Draw.mesh(pose, buffers, k.mesh, MIDDLE, size, k.glows ? 15728880 : light);
            }
         }

         pose.popPose();
         sheds(s, k);
      }
   }

   private static void trail(Shot s, Shot.Kind k, PoseStack pose, MultiBufferSource buffers, Vec3 at) {
      List<Vec3> line = new ArrayList<>();
      line.add(Vec3.ZERO);

      for (Vec3 w : s.been) {
         line.add(w.subtract(at));
      }

      Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position().subtract(at);
      int n = line.size();

      for (int pass = 0; pass < 2; pass++) {
         VertexConsumer vc = buffers.getBuffer(pass == 0 ? Draw.veil(Draw.TRAIL) : Draw.light(Draw.TRAIL));
         double wide = k.trail * s.size() * (pass == 0 ? 1.0 : 0.4);

         for (int i = 1; i < n; i++) {
            float a = 1.0F - (float)(i - 1) / (n - 1);
            float b = 1.0F - (float)i / (n - 1);
            Draw.strip(
               pose.last(),
               vc,
               line.get(i - 1),
               line.get(i),
               eye,
               wide * a,
               wide * b,
               0.0F,
               1.0F,
               pass == 0 ? k.look.main() : k.look.light(),
               0.8F * a,
               0.8F * b
            );
         }
      }
   }

   private static void sheds(Shot s, Shot.Kind k) {
      if (!(k.bits <= 0.0F) && s.shed != s.tickCount && s.level() instanceof ClientLevel l) {
         s.shed = s.tickCount;
         Vec3 var7 = s.middle();
         Vec3 back = s.getDeltaMovement().scale(-0.08);

         for (float n = s.lies() ? k.bits * 0.3F : k.bits; n > 0.0F; n--) {
            if (n >= 1.0F || l.getRandom().nextFloat() < n) {
               Vec3 o = var7.subtract(s.getDeltaMovement().scale(l.getRandom().nextDouble()));
               Glint.add(
                  l,
                  k.look.bits(),
                  o.x + l.getRandom().nextGaussian() * 0.06,
                  o.y + l.getRandom().nextGaussian() * 0.06,
                  o.z + l.getRandom().nextGaussian() * 0.06,
                  back.x + l.getRandom().nextGaussian() * 0.015,
                  back.y + l.getRandom().nextGaussian() * 0.015,
                  back.z + l.getRandom().nextGaussian() * 0.015,
                  Glint.colour(k.look, l.getRandom()),
                  0.06F,
                  14,
                  0.0
               );
            }
         }
      }
   }

   public static final class State extends EntityRenderState {
      private Shot shot;
      private float pt;
   }
}
