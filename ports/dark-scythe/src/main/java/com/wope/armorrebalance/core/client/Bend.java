package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.mixin.client.PartAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Elbows and knees for the game's straight limbs. */
public final class Bend {
   public static final float KNEE = 6.0F;
   public static final float ELBOW = 4.0F;
   private static final Map<ModelPart.Cube, List<Bend.Face>> FACES = new WeakHashMap<>();

   private Bend() {
   }

   /** Bends a limb and what is worn on it. */
   public static void set(ModelPart part, float angle, float joint) {
      ((Bend.Limb)(Object)part).darkscythe$bend(angle, joint);
      for (ModelPart over : ((PartAccess)(Object)part).darkscythe$children().values()) {
         ((Bend.Limb)(Object)over).darkscythe$bend(angle, joint);
      }
   }

   static float of(ModelPart part) {
      return ((Bend.Limb)(Object)part).darkscythe$bend();
   }

   static Cut.Bend cut(ModelPart part) {
      float a = of(part);
      return a == 0.0F ? null : cut(a, ((Bend.Limb)(Object)part).darkscythe$joint());
   }

   static Cut.Bend cut(float angle, float joint) {
      return new Cut.Bend(angle, joint, angle > 0.0F ? -2.0F : 2.0F);
   }

   /** Takes a pose at the shoulder down to where the bent hand is. */
   public static void hand(PoseStack pose, ModelPart arm) {
      float angle = of(arm);
      if (angle != 0.0F) {
         float joint = ((Bend.Limb)(Object)arm).darkscythe$joint();
         float edge = angle > 0.0F ? -2.0F : 2.0F;
         pose.translate(0.0F, joint / 16.0F, edge / 16.0F);
         pose.rotate(Axis.XP, angle);
         pose.translate(0.0F, -joint / 16.0F, -edge / 16.0F);
      }
   }

   public static void render(ModelPart part, PoseStack pose, VertexConsumer vc, int light, int overlay, int colour, float angle, float joint) {
      if (!part.visible) {
         return;
      }

      PartAccess in = (PartAccess)(Object)part;
      pose.pushPose();
      part.translateAndRotate(pose);
      if (!part.skipDraw) {
         Matrix4f m = pose.last().pose();
         Matrix3f nm = pose.last().normal();
         Vector3f p = new Vector3f();
         Vector3f n = new Vector3f();
         Cut.Bend bend = cut(angle, joint);
         for (ModelPart.Cube c : in.darkscythe$cubes()) {
            for (Bend.Face f : FACES.computeIfAbsent(c, Bend::faces)) {
               Cut.face(bend, f.at, f.uv, f.normal, (at, uv, normal) -> {
                  n.set(normal).mul(nm);
                  for (int i = 0; i < 4; i++) {
                     m.transformPosition(at[i].x / 16.0F, at[i].y / 16.0F, at[i].z / 16.0F, p);
                     vc.addVertex(p.x, p.y, p.z, colour, uv[i * 2], uv[i * 2 + 1], overlay, light, n.x, n.y, n.z);
                  }
               });
            }
         }
      }

      for (ModelPart child : in.darkscythe$children().values()) {
         child.render(pose, vc, light, overlay, colour);
      }

      pose.popPose();
   }

   private static List<Bend.Face> faces(ModelPart.Cube c) {
      List<Bend.Face> l = new ArrayList<>();
      for (ModelPart.Polygon g : c.polygons) {
         if (g == null) {
            continue;
         }

         Vector3f[] at = new Vector3f[4];
         float[] uv = new float[8];
         for (int i = 0; i < 4; i++) {
            ModelPart.Vertex v = g.vertices()[i];
            at[i] = new Vector3f(v.x(), v.y(), v.z());
            uv[i * 2] = v.u();
            uv[i * 2 + 1] = v.v();
         }

         Vector3fc n = g.normal();
         l.add(new Bend.Face(at, uv, new Vector3f(n)));
      }

      return l;
   }

   private record Face(Vector3f[] at, float[] uv, Vector3f normal) {
   }

   /** What a limb of the game's remembers of its bend. */
   public interface Limb {
      float darkscythe$bend();

      float darkscythe$joint();

      void darkscythe$bend(float angle, float joint);
   }
}
