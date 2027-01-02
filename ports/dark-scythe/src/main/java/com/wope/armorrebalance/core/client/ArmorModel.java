package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A suit with a shape of its own, on whatever body has it on. */
public final class ArmorModel {
   private static final ModelPart REST = new ModelPart(List.of(), Map.of());
   private static final Map<String, float[]> START = Map.of(
      "right_arm", new float[]{-5.0F, 2.0F}, "left_arm", new float[]{5.0F, 2.0F}, "right_leg", new float[]{-1.9F, 12.0F}, "left_leg", new float[]{1.9F, 12.0F}
   );
   private static final float[] MIDDLE = new float[]{0.0F, 0.0F};

   private ArmorModel() {
   }

   public static void render(
      PoseStack pose, SubmitNodeCollector out, ItemStack s, HumanoidRenderState state, EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> body
   ) {
      Mesh m = Dress.of(s);
      if (m != null) {
         Stood who = Stood.of(state);
         Buffers b = new Buffers();
         worn(m, body, who, state.ageInTicks, false, pose, b.getBuffer(s.hasFoil() ? RenderTypes.armorCutoutNoCullGlint(m.texture) : RenderTypes.entityCutout(m.texture)), light);
         if (m.glows) {
            worn(m, body, who, state.ageInTicks, true, pose, b.getBuffer(Types.glow(m.glow)), 15728880);
         }

         b.submit(out);
      }
   }

   private static void worn(Mesh mesh, HumanoidModel<?> m, Stood who, float time, boolean glow, PoseStack pose, VertexConsumer vc, int light) {
      LivingEntity e = who == null ? null : who.who();
      float pt = who == null ? 1.0F : who.pt();
      for (Mesh.Bone b : mesh.bones) {
         ModelPart on = part(m, b.name);
         if (on.visible) {
            draw(b, on, Bend.cut(on), move(b, m, e, pt, time), glow, pose, vc, light);
         }
      }
   }

   /** One limb by itself, hanging straight down from here but for its bend. */
   static void limb(Mesh mesh, String name, Cut.Bend bend, PoseStack pose, MultiBufferSource buffers, int light) {
      Mesh.Bone b = mesh.bone(name);
      if (b != null) {
         draw(b, REST, bend, null, false, pose, buffers.getBuffer(RenderTypes.entityCutout(mesh.texture)), light);
         if (mesh.glows) {
            draw(b, REST, bend, null, true, pose, buffers.getBuffer(Types.glow(mesh.glow)), 15728880);
         }
      }
   }

   private static ModelPart part(HumanoidModel<?> m, String bone) {
      return switch (bone) {
         case "right_arm" -> m.rightArm;
         case "left_arm" -> m.leftArm;
         case "right_leg" -> m.rightLeg;
         case "left_leg" -> m.leftLeg;
         case "head", "halo" -> m.head;
         default -> m.body;
      };
   }

   private static float ahead(ModelPart p) {
      Vector3f v = new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot).transform(new Vector3f(0.0F, 1.0F, 0.0F));
      return (float)Mth.atan2(-v.z, v.y);
   }

   private static Matrix4f move(Mesh.Bone b, HumanoidModel<?> m, LivingEntity e, float pt, float time) {
      Motion o = e == null ? Motion.STILL : Motion.of(e);
      return switch (b.name) {
         case "tail" -> Look.about(b.pivot, -o.back.get(pt), 0.0F, o.side.get(pt));
         case "scarf_end" -> Look.about(b.pivot, -o.end.get(pt), 0.0F, o.endSide.get(pt));
         case "front" -> Look.about(
            b.pivot, Mth.clamp(Math.max(o.front.get(pt), Math.max(ahead(m.rightLeg), ahead(m.leftLeg))) - ahead(m.body), 0.02F, 1.6F), 0.0F, 0.0F
         );
         case "back" -> Look.about(
            b.pivot, Mth.clamp(Math.min(-0.25F * o.back.get(pt), Math.min(ahead(m.rightLeg), ahead(m.leftLeg))) - ahead(m.body), -1.6F, 1.2F), 0.0F, 0.0F
         );
         case "halo" -> Look.about(b.pivot, 0.0F, 0.35F * Mth.sin(time * 0.03F), 0.0F).translate(0.0F, 0.45F * Mth.sin(time * 0.07F), 0.0F);
         default -> null;
      };
   }

   private static void draw(Mesh.Bone bone, ModelPart part, Cut.Bend limb, Matrix4f pre, boolean glow, PoseStack pose, VertexConsumer vc, int light) {
      float[] start = START.getOrDefault(bone.name, MIDDLE);
      Cut.Bend bend = start == MIDDLE ? null : limb;
      pose.pushPose();
      part.translateAndRotate(pose);
      if (bone.name.equals("left_leg")) {
         // where the legs meet, one of them is drawn on top
         pose.scale(1.006F, 1.0F, 1.006F);
      }

      Matrix4f m = pose.last().pose();
      Matrix3f nm = pose.last().normal();
      Vector3f v = new Vector3f();
      Vector3f w = new Vector3f();
      Vector3f lit = glow ? Types.lit() : null;
      Cut.Sink out = (to, uv, normal) -> {
         if (lit != null) {
            v.set(lit);
         } else {
            v.set(normal).mul(nm).normalize();
         }

         for (int i = 0; i < 4; i++) {
            m.transformPosition(to[i].x / 16.0F, to[i].y / 16.0F, to[i].z / 16.0F, w);
            vc.addVertex(w.x, w.y, w.z, -1, uv[i * 2], uv[i * 2 + 1], OverlayTexture.NO_OVERLAY, light, v.x, v.y, v.z);
         }
      };
      Vector3f[] at = new Vector3f[]{new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
      Vector3f n = new Vector3f();
      for (Mesh.Quad q : bone.quads) {
         if (glow && !q.glows()) {
            continue;
         }

         n.set(q.normal());
         if (pre != null) {
            pre.transformDirection(n);
         }

         n.set(-n.x, -n.y, n.z);
         for (int i = 0; i < 4; i++) {
            Vector3f p = at[i].set(q.pos()[i]);
            if (pre != null) {
               pre.transformPosition(p);
            }

            p.set(8.0F - p.x - start[0], 24.0F - p.y - start[1], p.z - 8.0F);
         }

         if (bend != null) {
            Cut.face(bend, at, q.uv(), n, out);
         } else {
            out.face(at, q.uv(), n);
         }
      }

      pose.popPose();
   }
}
