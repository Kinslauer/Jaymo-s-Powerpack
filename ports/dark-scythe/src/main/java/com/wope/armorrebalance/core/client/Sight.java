package com.wope.armorrebalance.core.client;

import java.util.Arrays;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Sight {
   private static final float HIGH = 0.7F;
   private static final float WIDE = 1.1F;
   private static final float ENOUGH = 0.44F;
   private static final float MOST = 1.0F;

   private Sight() {
   }

   public static float seen(Vector3f h, Quaternionf w, Vector3f shaft, float tip, Vector3f shield) {
      Vector3f d = w.transform(new Vector3f(shaft));
      Vector3f arm = Fighter.axes(h, 1).transform(new Vector3f(0.0F, -1.0F, 0.0F));
      float sum = 0.0F;
      float lx = 0.0F;
      float ly = 0.0F;
      boolean last = false;

      for (int i = 0; i <= 12; i++) {
         float r = 2.6F + (tip - 2.6F) * i / 12.0F;
         float z = -(h.z + d.z * r);
         if (z < 1.5F) {
            last = false;
         } else {
            float x = (h.x + d.x * r) / z;
            float y = (h.y + d.y * r) / z;
            boolean in = Math.abs(x) < 1.1F && Math.abs(y) < 0.7F && !arm(h, arm, x, y, z) && (shield == null || !shield(shield, x, y, z));
            if (in && last) {
               sum += Mth.sqrt((x - lx) * (x - lx) + (y - ly) * (y - ly));
            }

            last = in;
            lx = x;
            ly = y;
         }
      }

      return sum;
   }

   private static boolean arm(Vector3f h, Vector3f way, float x, float y, float z) {
      float side = way.y > 0.0F ? -1.0F : 1.0F;

      for (int i = 0; i <= 5; i++) {
         float r = i * 2.2F * side;
         float d = -(h.z + way.z * r);
         if (!(d < 1.5F) && !(d > z + 0.5F)) {
            float ax = (h.x + way.x * r) / d - x;
            float ay = (h.y + way.y * r) / d - y;
            float wide = 2.3F / d;
            if (ax * ax + ay * ay < wide * wide) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean shield(Vector3f o, float x, float y, float z) {
      float d = -o.z + 2.0F;
      return d > 1.0F && d < z && Math.abs(x - o.x / d) < 5.4F / d && Math.abs(y - o.y / d) < 6.0F / d;
   }

   public static void clears(Act a, Vector3f shaft, float tip, float size, boolean shield, Pose rest) {
      if (!(a.hit < 0.0F) && !a.kicks) {
         for (int i = 1; i < a.keys.size(); i++) {
            Pose e = a.keys.get(i).eye();
            if (a.keys.get(i).at() >= Math.min(a.from + 0.4F, a.hit) && (!Arrays.equals(e.v, rest.v) || !e.w.equals(rest.w))) {
               clear(e, shaft, tip, size, shield);
            }
         }
      }
   }

   private static void clear(Pose e, Vector3f shaft, float tip, float size, boolean shield) {
      float[] v = e.v;
      float far = -v[2];
      if (!(far < 7.0F) && !(Math.abs(v[0]) > 1.35F * far)) {
         Vector3f h = new Vector3f(v[0], v[1], v[2]);
         Vector3f other = shield ? new Vector3f(v[6], v[7], v[8]) : null;
         float b = (tip - v[14]) * size;
         if (!(seen(h, e.w, shaft, b, other) >= 0.44F)) {
            h.set(Mth.clamp(h.x, -0.7F * far, 0.72F * far), Math.max(h.y, -0.56F * far), h.z);
            Vector3f sight = new Vector3f(h).normalize();
            Vector3f right = new Vector3f(sight).cross(0.0F, 1.0F, 0.0F).normalize();
            Vector3f up = new Vector3f(right).cross(sight);
            Quaternionf best = null;
            float least = Float.MAX_VALUE;

            for (int n = 0; n <= 12; n++) {
               for (int m = 0; m < (n == 0 ? 1 : 16); m++) {
                  float turn = 1.0F * n / 12.0F;
                  float to = (float) (Math.PI * 2) * m / 16.0F;
                  float x = Mth.cos(to);
                  float y = Mth.sin(to);
                  Vector3f axis = new Vector3f(up).mul(x).add(new Vector3f(right).mul(-y)).negate();
                  Quaternionf w = new Quaternionf().rotationAxis(turn, axis.x, axis.y, axis.z).mul(e.w);
                  float cost = turn + 3.2F * Math.max(0.0F, 0.44F - seen(h, w, shaft, b, other)) + 0.12F * turn * (1.0F - (y * 0.75F - x * 0.66F));
                  if (cost < least) {
                     least = cost;
                     best = w;
                  }
               }
            }

            v[0] = h.x;
            v[1] = h.y;
            e.w.set(best);
         }
      }
   }
}
