package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.compat.Emf;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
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
   private static LivingEntity drawn;
   private static final Matrix4f AXES = new Matrix4f();
   private static final Map<PlayerModel<?>, float[]> MOVED = new WeakHashMap<>();

   private Poser() {
   }

   static boolean alone(LivingEntity p) {
      if (!Emf.yields()) {
         return false;
      } else {
         Fighter f = Fighters.of(p);
         return f != null && (f.own.at > 0.02F || f.own.was > 0.02F);
      }
   }

   static boolean left(LivingEntity p) {
      return p.getMainArm() == HumanoidArm.LEFT != Arms.bow(p.getMainHandItem());
   }

   public static void straighten(PlayerModel<?> m) {
      for (ModelPart part : new ModelPart[]{m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.rightSleeve, m.leftSleeve, m.rightPants, m.leftPants}) {
         Bend.set(part, 0.0F, 0.0F);
      }

      float[] o = MOVED.remove(m);
      if (o != null) {
         m.body.x = o[0];
         m.body.z = o[1];
         m.body.zRot = o[2];
         m.head.x = o[3];
         m.head.z = o[4];
         m.head.zRot = o[5];
         m.rightLeg.x = -1.9F;
         m.leftLeg.x = 1.9F;
      }
   }

   public static void lean(AbstractClientPlayer p, PoseStack pose, float pt) {
      Fighter f = Fighters.of(p);
      if (f != null) {
         float w = share(f.legs, pt);
         if (!(w < 0.01F)) {
            Body b = f.body(pt);
            Quaternionf q = left(p) ? V.mirror(b.whole) : new Quaternionf(b.whole);
            if (w < 1.0F) {
               q = new Quaternionf().slerp(q, w);
            }

            pose.translate(0.0F, w * (b.rise * 0.05859375F + (p.isCrouching() ? 0.125F : 0.0F)) + 0.9F, 0.0F);
            pose.rotate(q);
            pose.translate(0.0F, -0.9F, 0.0F);
         }
      }
   }

   static float share(Spring s, float pt) {
      return V.clamp(s.get(pt), 0.0, 1.0);
   }

   public static void pose(AbstractClientPlayer p, PlayerModel<?> m, PoseStack stack, float pt) {
      fights(p, m, stack, pt);

      for (Reach.Later l : Reach.LATER) {
         l.pose(p, m, pt);
      }
   }

   private static void fights(AbstractClientPlayer p, PlayerModel<?> m, PoseStack stack, float pt) {
      drawn = null;
      Fighter f = Fighters.of(p);
      if (f != null) {
         Fighters.foreign(p, Limbs.foreign(m.rightLeg) || Limbs.foreign(m.leftLeg) || Fighters.bare(p) && strange(m));
         if (Fighters.bare(p)) {
            theirs(p, m);
         }

         float own = share(f.own, pt);
         float legs = share(f.legs, pt);
         if (!(own < 0.01F) || !(legs < 0.01F)) {
            drawn = p;
            AXES.set(stack.last().pose());
            Body b = f.body(pt);
            boolean left = left(p);
            MOVED.putIfAbsent(m, new float[]{m.body.x, m.body.z, m.body.zRot, m.head.x, m.head.z, m.head.zRot});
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
                     Bend.set(part, b.bent(k) * w, k < 2 ? 4.0F : 6.0F);
                  }
               }
            }

            Vec3 d = V.back(V.upright(Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)).mul(left ? V.mirror(b.whole) : new Quaternionf(b.whole)), p.getViewVector(pt));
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
            m.hat.copyFrom(m.head);
            m.jacket.copyFrom(m.body);
            m.leftPants.copyFrom(m.leftLeg);
            m.rightPants.copyFrom(m.rightLeg);
            m.leftSleeve.copyFrom(m.leftArm);
            m.rightSleeve.copyFrom(m.rightArm);
            if (alone(p)) {
               for (ModelPart part : new ModelPart[]{m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.rightSleeve, m.leftSleeve, m.rightPants, m.leftPants}) {
                  part.visible = false;
               }
            }
         }
      }
   }

   private static boolean strange(PlayerModel<?> m) {
      return !m.riding
         && (Math.abs(m.rightLeg.yRot) > 0.05F || Math.abs(m.leftLeg.yRot) > 0.05F || Math.abs(m.rightLeg.zRot) > 0.05F || Math.abs(m.leftLeg.zRot) > 0.05F);
   }

   private static void theirs(LivingEntity p, PlayerModel<?> m) {
      boolean left = left(p);
      boolean both = m.rightArmPose.isTwoHanded() || m.leftArmPose.isTwoHanded();

      for (int k = 0; k < 2; k++) {
         boolean right = k == 0 != left;
         ArmPose how = right ? m.rightArmPose : m.leftArmPose;
         ModelPart arm = right ? m.rightArm : m.leftArm;
         if (both || how != ArmPose.EMPTY && how != ArmPose.ITEM || m.attackTime <= 0.0F && (Math.abs(arm.yRot) > 0.03F || Math.abs(arm.zRot) > 0.13F)) {
            Fighters.theirs(p, k);
         }
      }
   }

   public static void other() {
      drawn = null;
   }

   public static boolean holds(LivingEntity who, boolean main, float pt) {
      if (drawn != null && drawn == who) {
         Fighter f = Fighters.of(who);
         return f != null && share(f.own, pt) * share(f.arm[main ? 0 : 1], pt) > 0.01F && (main ? Core.armed(who) : Core.guarded(who));
      } else {
         return false;
      }
   }

   public static void things(PoseStack pose, LivingEntity who, ItemStack stack, boolean main, float pt, MultiBufferSource buffers, int light) {
      Fighter f = Fighters.of(who);
      float w = share(f.own, pt) * share(f.arm[main ? 0 : 1], pt);
      Body b = f.body(pt);
      boolean left = left(who);
      Matrix4f to;
      if (main) {
         to = held(f, b, left);
      } else {
         Quaternionf q = left ? V.mirror(b.shield) : new Quaternionf(b.shield);
         to = new Matrix4f()
            .scale(-1.0F, -1.0F, 1.0F)
            .translate((left ? -b.other.x : b.other.x) / 16.0F, b.other.y / 16.0F - 1.5F, b.other.z / 16.0F)
            .rotate(q)
            .scale(f.shield.size);
      }

      pose.pushPose();
      blend(pose, new Matrix4f(AXES).mul(to), new Matrix4f(AXES).mul(rest(who, main, f, b, to)), w);
      Things.draw(stack, main ? f.shape : f.shield, who, pose, buffers, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
      if (main && !(w < 0.5F)) {
         pose.pushPose();
         pose.last().pose().set(new Matrix4f(AXES).scale(-1.0F, -1.0F, 1.0F).translate(0.0F, -1.5F, 0.0F));
         pose.last().normal().set(new Matrix3f(pose.last().pose()).normal());
         f.style.more(f, pt, b.fist, b.other, b.weapon, 1.0F, left, pose, buffers, light);
         pose.popPose();
      }
   }

   static Vector3f flip(Vector3f v, boolean left) {
      return new Vector3f(left ? -v.x : v.x, v.y, v.z);
   }

   private static Matrix4f rest(LivingEntity who, boolean main, Fighter f, Body b, Matrix4f ours) {
      int k = main != left(who) ? 1 : -1;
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
