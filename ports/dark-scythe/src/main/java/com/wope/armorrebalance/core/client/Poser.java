package com.wope.armorrebalance.core.client;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.Core;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Poser {
   private Poser() {
   }

   static boolean left(LivingEntity p) {
      return p.getMainArm() == HumanoidArm.LEFT;
   }

   /** Before the game poses a body: nothing is bent of what was bent for the last one. */
   public static void straighten(HumanoidModel<?> m) {
      Bend.set(m.rightArm, 0.0F, 0.0F);
      Bend.set(m.leftArm, 0.0F, 0.0F);
      Bend.set(m.rightLeg, 0.0F, 0.0F);
      Bend.set(m.leftLeg, 0.0F, 0.0F);
   }

   public static void lean(AvatarRenderState state, PoseStack pose) {
      Stood s = Stood.of(state);
      Fighter f = s == null ? null : Fighters.of(s.who());
      if (f != null) {
         float w = share(f.legs, s.pt());
         if (!(w < 0.01F)) {
            Body b = f.body(s.pt());
            Quaternionf q = left(s.who()) ? V.mirror(b.whole) : new Quaternionf(b.whole);
            if (w < 1.0F) {
               q = new Quaternionf().slerp(q, w);
            }

            pose.translate(0.0F, w * (b.rise * Fighter.U + (state.isCrouching ? 0.125F : 0.0F)) + Fighter.MIDDLE, 0.0F);
            pose.rotate(q);
            pose.translate(0.0F, -Fighter.MIDDLE, 0.0F);
         }
      }
   }

   static float share(Spring s, float pt) {
      return V.clamp(s.get(pt), 0.0, 1.0);
   }

   /** After the game has posed a body, or the armour on it. */
   public static void pose(HumanoidRenderState state, HumanoidModel<?> m) {
      Stood s = Stood.of(state);
      if (s != null && s.who() instanceof AbstractClientPlayer p) {
         fights(p, state, m, s.pt());
      }
   }

   private static void fights(AbstractClientPlayer p, HumanoidRenderState state, HumanoidModel<?> m, float pt) {
      Fighter f = Fighters.of(p);
      if (f == null) {
         return;
      }

      if (m instanceof PlayerModel) {
         Fighters.foreign(p, Fighters.bare(p) && strange(state, m));
         if (Fighters.bare(p)) {
            theirs(p, state, m);
         }
      }

      float own = share(f.own, pt);
      float legs = share(f.legs, pt);
      if (own < 0.01F && legs < 0.01F) {
         return;
      }

      Body b = f.body(pt);
      boolean left = left(p);
      Quaternionf t = left ? V.mirror(b.trunk) : b.trunk;
      Vector3f neck = t.transform(new Vector3f(0.0F, -12.0F, 0.0F)).add(0.0F, 12.0F, 0.0F);
      put(m.body, t, neck, own);
      for (int k = 0; k < 4; k++) {
         int to = left ? k ^ 1 : k;
         ModelPart part = to == 0 ? m.rightArm : (to == 1 ? m.leftArm : (to == 2 ? m.rightLeg : m.leftLeg));
         float w = k < 2 ? own * share(f.arm[k], pt) : legs;
         if (!(w < 0.01F) || k <= 1) {
            Vector3f at = new Vector3f();
            Quaternionf q = b.placed(k, at);
            if (left) {
               at.x = -at.x;
               q = V.mirror(q);
            }

            if (k < 2 && w < 1.0F) {
               part.setPos(Mth.lerp(own, part.x, at.x), Mth.lerp(own, part.y, at.y), Mth.lerp(own, part.z, at.z));
            }

            if (!(w < 0.01F)) {
               put(part, q, at, w);
               Bend.set(part, b.bent(k) * w, k < 2 ? Bend.ELBOW : Bend.KNEE);
            }
         }
      }

      Vec3 d = V.back(
         V.upright(Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)).mul(left ? V.mirror(b.whole) : new Quaternionf(b.whole)), p.getViewVector(pt)
      );
      boolean over = f.tumbles();
      float yaw = over ? 0.0F : Mth.clamp((float)Math.atan2(d.x, -d.z), -1.15F, 1.15F);
      float pitch = over ? 0.0F : Mth.clamp((float)(-Math.asin(Mth.clamp(d.y, -1.0, 1.0))), -1.25F, 1.05F);
      if (legs > 0.01F) {
         m.head.xRot = Mth.lerp(own, m.head.xRot, pitch);
         m.head.yRot = yaw + (1.0F - own) * V.wrap(m.head.yRot - yaw);
      }

      m.head.zRot = Mth.lerp(own, m.head.zRot, 0.0F);
      m.head.xRot = m.head.xRot + b.nod * own;
      m.head.setPos(Mth.lerp(own, m.head.x, neck.x), Mth.lerp(own, m.head.y, neck.y), Mth.lerp(own, m.head.z, neck.z));
   }

   /** Somebody else has moved these legs as walking never does. */
   private static boolean strange(HumanoidRenderState s, HumanoidModel<?> m) {
      return !s.isPassenger
         && (Math.abs(m.rightLeg.yRot) > 0.05F || Math.abs(m.leftLeg.yRot) > 0.05F || Math.abs(m.rightLeg.zRot) > 0.05F || Math.abs(m.leftLeg.zRot) > 0.05F);
   }

   private static void theirs(LivingEntity p, HumanoidRenderState s, HumanoidModel<?> m) {
      boolean left = left(p);
      boolean both = s.rightArmPose.isTwoHanded() || s.leftArmPose.isTwoHanded();
      for (int k = 0; k < 2; k++) {
         boolean right = k == 0 != left;
         HumanoidModel.ArmPose how = right ? s.rightArmPose : s.leftArmPose;
         ModelPart arm = right ? m.rightArm : m.leftArm;
         if (both
            || how != HumanoidModel.ArmPose.EMPTY && how != HumanoidModel.ArmPose.ITEM
            || s.swingAnimation <= 0.0F && (Math.abs(arm.yRot) > 0.03F || Math.abs(arm.zRot) > 0.13F)) {
            Fighters.theirs(p, k);
         }
      }
   }

   /** Draws the weapon where our pose has it. False: the game draws what this hand holds, in the hand. */
   public static boolean things(ArmedEntityRenderState state, ItemStack stack, HumanoidArm arm, PoseStack pose, SubmitNodeCollector out, int light) {
      Stood s = Stood.of(state);
      Fighter f = s == null || arm != state.mainArm || stack.isEmpty() ? null : Fighters.of(s.who());
      if (f == null || f.shape.mesh == null || !Core.armed(s.who()) || share(f.own, s.pt()) * share(f.arm[0], s.pt()) <= 0.01F) {
         return false;
      }

      Buffers b = new Buffers();
      trail(f, s, pose, b);
      weapon(f, s, stack, pose, b, light);
      b.submit(out);
      return true;
   }

   private static void trail(Fighter f, Stood s, PoseStack pose, MultiBufferSource buffers) {
      float k = f.trail(s.pt());
      if (!(k <= 0.0F) && Fighters.TRAIL.get()) {
         Vector3f[][] rim = Trail.rim(f, s.pt(), false);
         boolean left = left(s.who());
         for (Vector3f[] r : rim) {
            for (Vector3f v : r) {
               v.set((left ? v.x : -v.x) / 16.0F, (24.0F - v.y) / 16.0F, v.z / 16.0F);
            }
         }

         Trail.draw(rim, f.shape.colour, k, pose.last().pose(), buffers);
      }
   }

   private static void weapon(Fighter f, Stood s, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
      float pt = s.pt();
      float w = share(f.own, pt) * share(f.arm[0], pt);
      Body b = f.body(pt);
      boolean left = left(s.who());
      Matrix4f axes = new Matrix4f(pose.last().pose());
      Matrix4f to = held(f, b, left);
      pose.pushPose();
      blend(pose, new Matrix4f(axes).mul(to), new Matrix4f(axes).mul(rest(s.who(), to)), w);
      Things.draw(stack, f.shape, s.who(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
      if (!(w < 0.5F)) {
         pose.pushPose();
         pose.last().pose().set(new Matrix4f(axes).scale(-1.0F, -1.0F, 1.0F).translate(0.0F, -1.5F, 0.0F));
         pose.last().normal().set(new Matrix3f(pose.last().pose()).normal());
         f.style.more(f, pt, b.fist, b.other, b.weapon, 1.0F, left, pose, buffers, light);
         pose.popPose();
      }
   }

   static Vector3f flip(Vector3f v, boolean left) {
      return new Vector3f(left ? -v.x : v.x, v.y, v.z);
   }

   private static Matrix4f rest(LivingEntity who, Matrix4f ours) {
      int k = left(who) ? -1 : 1;
      return new Matrix4f().scale(-1.0F, -1.0F, 1.0F).translate(k * 6 / 16.0F, -0.75F, -0.0625F).rotateX(-0.9F).scale(ours.getScale(new Vector3f()).x);
   }

   private static void blend(PoseStack pose, Matrix4f to, Matrix4f at, float w) {
      if (w < 1.0F) {
         Vector3f a = at.getTranslation(new Vector3f());
         Vector3f b = to.getTranslation(new Vector3f());
         float s0 = at.getScale(new Vector3f()).x;
         float s1 = to.getScale(new Vector3f()).x;
         Quaternionf q = at.getUnnormalizedRotation(new Quaternionf()).normalize().slerp(to.getUnnormalizedRotation(new Quaternionf()).normalize(), w);
         to = new Matrix4f().translate(a.lerp(b, w)).rotate(q).scale(Mth.lerp(w, s0, s1));
      }

      pose.last().pose().set(to);
      pose.last().normal().set(new Matrix3f(to).normal());
   }

   static Matrix4f held(Fighter f, Body b, boolean left) {
      Matrix4f trunkless = new Matrix4f().scale(-1.0F, -1.0F, 1.0F).translate(0.0F, -1.5F, 0.0F);
      Vector3f h = b.fist;
      Quaternionf q = b.weapon;
      if (left) {
         q = V.mirror(q);
         if (f.shape.sided) {
            q = q.rotateY((float) Math.PI);
         }
      }

      trunkless.translate((left ? -h.x : h.x) / 16.0F, h.y / 16.0F, h.z / 16.0F).rotate(q).scale(f.shape.size);
      Vector3f s = f.style.shaft;
      return trunkless.translate(-s.x * b.slip / 16.0F / f.shape.size, -s.y * b.slip / 16.0F / f.shape.size, -s.z * b.slip / 16.0F / f.shape.size);
   }

   private static void put(ModelPart part, Quaternionf q, Vector3f at, float w) {
      euler(part, w < 1.0F ? new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot).slerp(q, w) : q);
      part.setPos(Mth.lerp(w, part.x, at.x), Mth.lerp(w, part.y, at.y), Mth.lerp(w, part.z, at.z));
   }

   public static void euler(ModelPart part, Quaternionf q) {
      Matrix3f m = q.get(new Matrix3f());
      part.yRot = (float)Math.asin(Mth.clamp(-m.m02(), -1.0F, 1.0F));
      if (Math.abs(m.m02()) < 0.9999F) {
         part.xRot = (float)Math.atan2(m.m12(), m.m22());
         part.zRot = (float)Math.atan2(m.m01(), m.m00());
      } else {
         part.xRot = 0.0F;
         part.zRot = (float)Math.atan2(-m.m10(), m.m11());
      }
   }
}
