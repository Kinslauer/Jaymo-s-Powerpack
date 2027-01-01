package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.VanillaAccess;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelPart.Cube;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class Bend {
   public static final float KNEE = 6.0F;
   public static final float ELBOW = 4.0F;
   private static Field cubes;
   private static Field inside;
   private static final Map<Cube, List<Bend.Face>> FACES = new WeakHashMap<>();

   private Bend() {
   }

   public static void set(ModelPart part, float angle, float joint) {
      ((Bend.Limb)part).armorrebalance$bend(angle, joint);
   }

   static float of(ModelPart part) {
      return ((Bend.Limb)part).armorrebalance$bend();
   }

   public static void hand(PoseStack pose, float angle, float joint) {
      float edge = angle > 0.0F ? -2.0F : 2.0F;
      pose.translate(0.0F, joint / 16.0F, edge / 16.0F);
      pose.rotate(Axis.XP, angle);
      pose.translate(0.0F, -joint / 16.0F, -edge / 16.0F);
   }

   public static void render(ModelPart part, PoseStack pose, VertexConsumer vc, int light, int overlay, int colour, float angle, float joint) {
      if (part.visible) {
         try {
            if (cubes == null) {
               inside = VanillaAccess.findField(ModelPart.class, "children");
               cubes = VanillaAccess.findField(ModelPart.class, "cubes");
            }

            pose.pushPose();
            part.translateAndRotate(pose);
            if (!part.skipDraw) {
               Matrix4f m = pose.last().pose();
               Matrix3f nm = pose.last().normal();
               Vector3f p = new Vector3f();
               Vector3f n = new Vector3f();
               Cut.Bend bend = new Cut.Bend(angle, joint, angle > 0.0F ? -2.0F : 2.0F);

               for (Cube c : (List)cubes.get(part)) {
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

            for (ModelPart child : ((Map)inside.get(part)).values()) {
               child.render(pose, vc, light, overlay, colour);
            }

            pose.popPose();
         } catch (IllegalAccessException var17) {
            throw new IllegalStateException(var17);
         }
      }
   }

   private static List<Bend.Face> faces(Cube c) {
      List<Bend.Face> l = new ArrayList<>();
      c.compile(new PoseStack().last(), new Bend.Catch(l), 0, 0, -1);
      return l;
   }

   private static final class Catch implements VertexConsumer {
      private final List<Bend.Face> to;
      private final Vector3f[] at = new Vector3f[4];
      private final float[] uv = new float[8];
      private int n;

      Catch(List<Bend.Face> to) {
         this.to = to;
      }

      public void addVertex(float x, float y, float z, int colour, float u, float v, int overlay, int light, float nx, float ny, float nz) {
         this.at[this.n] = new Vector3f(x, y, z).mul(16.0F);
         this.uv[this.n * 2] = u;
         this.uv[this.n * 2 + 1] = v;
         if (++this.n >= 4) {
            this.n = 0;
            this.to.add(new Bend.Face((Vector3f[])this.at.clone(), (float[])this.uv.clone(), new Vector3f(nx, ny, nz)));
         }
      }

      public VertexConsumer addVertex(float x, float y, float z) {
         return this;
      }

      public VertexConsumer setColor(int r, int g, int b, int a) {
         return this;
      }

      public VertexConsumer setUv(float u, float v) {
         return this;
      }

      public VertexConsumer setUv1(int u, int v) {
         return this;
      }

      public VertexConsumer setUv2(int u, int v) {
         return this;
      }

      public VertexConsumer setNormal(float x, float y, float z) {
         return this;
      }
   }

   private record Face(Vector3f[] at, float[] uv, Vector3f normal) {
   }

   public interface Limb {
      float armorrebalance$bend();

      float armorrebalance$joint();

      void armorrebalance$bend(float var1, float var2);
   }
}
