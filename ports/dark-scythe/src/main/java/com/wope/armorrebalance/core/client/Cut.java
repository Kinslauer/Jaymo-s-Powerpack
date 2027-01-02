package com.wope.armorrebalance.core.client;

import org.joml.Vector3f;

final class Cut {
   private static final float MOST = 5.5F;
   private static final float WIDER = 1.008F;

   private Cut() {
   }

   private static float mitre(float z, Cut.Bend b) {
      return Math.min((z - b.edge) * (float)Math.tan(b.angle / 2.0F), 5.5F);
   }

   static void face(Cut.Bend b, Vector3f[] at, float[] uv, Vector3f normal, Cut.Sink sink) {
      int below = 0;

      for (Vector3f p : at) {
         if (p.y > b.joint) {
            below++;
         }
      }

      boolean apart = below == 2 && at[0].y > b.joint != at[2].y > b.joint;
      if (apart || below < 2) {
         piece(at, uv, normal, true, apart, b, sink);
      }

      if (apart || below > 1) {
         piece(at, uv, normal, false, apart, b, sink);
      }
   }

   private static void piece(Vector3f[] at, float[] uv, Vector3f normal, boolean upper, boolean cut, Cut.Bend b, Cut.Sink sink) {
      float joint = b.joint;
      Vector3f[] o = new Vector3f[4];
      float[] w = (float[])uv.clone();

      for (int i = 0; i < 4; i++) {
         o[i] = new Vector3f(at[i]);
         if (cut && (upper ? at[i].y > joint : at[i].y < joint)) {
            int k = upper == at[(i + 1) % 4].y > joint ? (i + 3) % 4 : (i + 1) % 4;
            float to = joint + (upper ? -1 : 1) * mitre(at[i].z, b);
            float t = (to - at[i].y) / (at[k].y - at[i].y);
            o[i].lerp(at[k], t);
            w[i * 2] = w[i * 2] + (uv[k * 2] - uv[i * 2]) * t;
            w[i * 2 + 1] = w[i * 2 + 1] + (uv[k * 2 + 1] - uv[i * 2 + 1]) * t;
         }

         if (!upper) {
            turn(o[i], b);
            o[i].x *= 1.008F;
         }
      }

      Vector3f n = new Vector3f(normal);
      if (!upper) {
         n.rotateX(b.angle);
      }

      sink.face(o, w, n);
   }

   private static void turn(Vector3f p, Cut.Bend b) {
      float s = (float)Math.sin(b.angle);
      float c = (float)Math.cos(b.angle);
      float y = p.y - b.joint;
      float z = p.z - b.edge;
      p.y = b.joint + y * c - z * s;
      p.z = b.edge + y * s + z * c;
   }

   record Bend(float angle, float joint, float edge) {
   }

   interface Sink {
      void face(Vector3f[] var1, float[] var2, Vector3f var3);
   }
}
