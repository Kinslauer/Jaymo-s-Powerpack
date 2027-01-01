package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wope.armorrebalance.core.skill.client.Draw;
import com.wope.armorrebalance.gear.Shape;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class Trail {
   private static final int PARTS = 9;
   private static final float LONG = 1.7F;

   private Trail() {
   }

   static Vector3f[][] rim(Fighter f, float pt, boolean eye) {
      Vector3f[][] r = new Vector3f[2][10];
      Style s = f.style;
      Shape w = f.shape;

      for (int i = 0; i <= 9; i++) {
         float back = Math.min(1.7F, f.blow.clock(pt)) * i / 9.0F;
         if (!eye) {
            Body b = f.earlier(pt, back);
            r[0][i] = turned(b.on(s, w.root, w.near), b, f.body(pt));
            r[1][i] = turned(b.on(s, w.tip, w.near), b, f.body(pt));
         } else {
            Pose p = f.earlierEye(pt, back);

            for (int j = 0; j < 2; j++) {
               r[j][i] = p.w
                  .transform(new Vector3f(s.shaft).mul((j == 0 ? w.root : w.tip) - p.v[14]).add(w.near, 0.0F, 0.0F))
                  .mul(s.eyeSize)
                  .add(p.v[0], p.v[1], p.v[2]);
            }
         }
      }

      return r;
   }

   private static Vector3f turned(Vector3f v, Body then, Body now) {
      float mid = 15.36F;
      then.whole.transform(v.sub(0.0F, mid, 0.0F)).add(0.0F, then.rise - now.rise, 0.0F);
      return now.whole.transformInverse(v).add(0.0F, mid, 0.0F);
   }

   static void draw(Vector3f[][] rim, int colour, float strong, Matrix4f m, MultiBufferSource buffers) {
      for (int pass = 0; pass < 2; pass++) {
         VertexConsumer vc = buffers.getBuffer(pass == 0 ? Draw.veil(Draw.TRAIL) : Draw.light(Draw.TRAIL));

         for (int i = 0; i < 9; i++) {
            float a = 1.0F - i / 9.0F;
            float c = 1.0F - (i + 1) / 9.0F;
            float k = strong * (pass == 0 ? 0.62F : 0.25F);
            put(vc, m, rim[0][i], colour, 0.0F);
            put(vc, m, rim[1][i], colour, k * a * a);
            put(vc, m, rim[1][i + 1], colour, k * c * c);
            put(vc, m, rim[0][i + 1], colour, 0.0F);
         }
      }
   }

   private static void put(VertexConsumer vc, Matrix4f m, Vector3f p, int rgb, float a) {
      Draw.point(m, vc, (double)p.x, (double)p.y, (double)p.z, 0.5F, 0.5F, rgb, a);
   }
}
