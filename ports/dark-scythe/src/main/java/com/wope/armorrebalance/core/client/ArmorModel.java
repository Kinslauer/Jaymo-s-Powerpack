package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wope.armorrebalance.gear.Garment;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ArmorModel extends HumanoidModel<LivingEntity> {
   private final EquipmentSlot slot;
   private Mesh mesh;
   private LivingEntity who;
   private boolean skips;
   private int wear;
   private static final Map<EquipmentSlot, ArmorModel> MODELS = new EnumMap<>(EquipmentSlot.class);
   private static final ModelPart REST = new ModelPart(List.of(), Map.of());
   private static final Map<String, float[]> START = Map.of(
      "right_arm", new float[]{-5.0F, 2.0F}, "left_arm", new float[]{5.0F, 2.0F}, "right_leg", new float[]{-1.9F, 12.0F}, "left_leg", new float[]{1.9F, 12.0F}
   );
   private static final float[] MIDDLE = new float[]{0.0F, 0.0F};

   private ArmorModel(EquipmentSlot slot) {
      super(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F).getRoot().bake(64, 64));
      this.slot = slot;
   }

   static ArmorModel of(LivingEntity e, ItemStack s, EquipmentSlot slot) {
      ArmorModel m = MODELS.computeIfAbsent(slot, ArmorModel::new);
      Identifier of = Dress.of(s);
      m.mesh = of == null ? null : Mesh.get(of);
      m.who = e;
      m.wear = Worn.stage(s);
      m.skips = s.getItem() instanceof Garment g && !g.hasCustomColor(s);
      return m;
   }

   public Identifier wears() {
      return this.mesh == null ? null : this.mesh.id;
   }

   public void renderToBuffer(PoseStack pose, VertexConsumer vc, int light, int overlay, int colour) {
      if (this.skips) {
         this.skips = false;
      } else {
         if (this.mesh != null) {
            worn(
               this.mesh,
               this.wear,
               this.slot,
               this,
               this.who,
               Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true),
               false,
               pose,
               Tint.of(vc, colour & 16777215),
               light,
               overlay
            );
         }
      }
   }

   static void worn(
      Mesh mesh,
      int wear,
      EquipmentSlot slot,
      HumanoidModel<?> m,
      LivingEntity e,
      float pt,
      boolean glow,
      PoseStack pose,
      VertexConsumer vc,
      int light,
      int overlay
   ) {
      pose.pushPose();
      if (m.young) {
         boolean head = slot == EquipmentSlot.HEAD;
         pose.scale(head ? 0.75F : 0.5F, head ? 0.75F : 0.5F, head ? 0.75F : 0.5F);
         pose.translate(0.0F, head ? 1.0F : 1.5F, 0.0F);
      }

      HumanoidModel<?> body = body(e, m);
      float time = e == null ? 0.0F : e.tickCount + pt;

      for (Mesh.Bone b : mesh.bones) {
         ModelPart on = part(m, b.name);
         if (on.visible || glow && Poser.alone(e)) {
            draw(b, wear, on, part(body, b.name), move(b, m, e, pt, time), glow, pose, vc, light, overlay);
         }
      }

      pose.popPose();
   }

   static void sleeve(Mesh mesh, int wear, boolean left, boolean glow, PoseStack pose, VertexConsumer vc, int light) {
      limb(mesh, wear, left ? "left_arm" : "right_arm", glow, pose, vc, light);
   }

   static void limb(Mesh mesh, int wear, String name, boolean glow, PoseStack pose, VertexConsumer vc, int light) {
      Mesh.Bone b = mesh.bone(name);
      if (b != null) {
         draw(b, wear, REST, REST, null, glow, pose, vc, light, OverlayTexture.NO_OVERLAY);
      }
   }

   public static void on(ModelPart part, Mesh.Bone b, Matrix4f pre, boolean mirror, PoseStack pose, VertexConsumer vc, int light) {
      pose.pushPose();
      part.translateAndRotate(pose);
      if (mirror) {
         pose.last().pose().scale(-1.0F, 1.0F, 1.0F);
         pose.last().normal().scale(-1.0F, 1.0F, 1.0F);
      }

      draw(b, 0, REST, REST, pre, false, pose, vc, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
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

   private static HumanoidModel<?> body(LivingEntity e, HumanoidModel<?> armour) {
      return e != null
            && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof LivingEntityRenderer<?, ?> r
            && r.getModel() instanceof HumanoidModel<?> h
         ? h
         : armour;
   }

   private static float ahead(ModelPart p) {
      Vector3f v = new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot).transform(new Vector3f(0.0F, 1.0F, 0.0F));
      return (float)Mth.atan2(-v.z, v.y);
   }

   private static Matrix4f move(Mesh.Bone b, HumanoidModel<?> m, LivingEntity e, float pt, float time) {
      String var5 = b.name;
      switch (var5) {
         case "tail":
         case "scarf_end": {
            Motion o = e == null ? Motion.STILL : Motion.of(e);
            boolean end = b.name.equals("scarf_end");
            return Look.about(b.pivot, -(end ? o.end : o.back).get(pt), 0.0F, (end ? o.endSide : o.side).get(pt));
         }
         case "front": {
            Motion o = e == null ? Motion.STILL : Motion.of(e);
            return Look.about(
               b.pivot, Mth.clamp(Math.max(o.front.get(pt), Math.max(ahead(m.rightLeg), ahead(m.leftLeg))) - ahead(m.body), 0.02F, 1.6F), 0.0F, 0.0F
            );
         }
         case "back": {
            Motion o = e == null ? Motion.STILL : Motion.of(e);
            return Look.about(
               b.pivot, Mth.clamp(Math.min(-0.25F * o.back.get(pt), Math.min(ahead(m.rightLeg), ahead(m.leftLeg))) - ahead(m.body), -1.6F, 1.2F), 0.0F, 0.0F
            );
         }
         case "halo":
            return Look.about(b.pivot, 0.0F, 0.35F * Mth.sin(time * 0.03F), 0.0F).translate(0.0F, 0.45F * Mth.sin(time * 0.07F), 0.0F);
         default:
            return null;
      }
   }

   private static void draw(
      Mesh.Bone bone, int wear, ModelPart part, ModelPart skin, Matrix4f pre, boolean glow, PoseStack pose, VertexConsumer vc, int light, int overlay
   ) {
      float[] start = START.getOrDefault(bone.name, MIDDLE);
      Cut.Bend bend = start == MIDDLE ? null : Limbs.of(part, skin);
      pose.pushPose();
      part.translateAndRotate(pose);
      if (bone.name.equals("left_leg")) {
         pose.scale(1.006F, 1.0F, 1.006F);
      }

      Matrix4f m = pose.last().pose();
      Matrix3f nm = pose.last().normal();
      Vector3f v = new Vector3f();
      Vector3f w = new Vector3f();
      Vector3f lit = glow ? Types.lit(null) : null;
      Cut.Sink out = (atx, uv, normal) -> {
         if (lit != null) {
            v.set(lit);
         } else {
            v.set(normal).mul(nm).normalize();
         }

         for (int ix = 0; ix < 4; ix++) {
            m.transformPosition(atx[ix].x / 16.0F, atx[ix].y / 16.0F, atx[ix].z / 16.0F, w);
            vc.addVertex(w.x, w.y, w.z, -1, uv[ix * 2], uv[ix * 2 + 1], overlay, light, v.x, v.y, v.z);
         }
      };
      Vector3f[] at = new Vector3f[]{new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
      Vector3f n = new Vector3f();
      BitSet gone = wear == 0 ? null : bone.gone(wear);

      for (int f = 0; f < bone.quads.size(); f++) {
         Mesh.Quad q = bone.quads.get(f);
         if ((!glow || q.glows()) && (gone == null || !gone.get(f))) {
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
      }

      pose.popPose();
   }
}
