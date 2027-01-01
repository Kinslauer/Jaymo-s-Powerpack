package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.gear.Shape;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Clear {
   private static final float FAR = 3.2F;
   private static final float TURN = 0.5F;
   private static final int TIMES = 6;
   private static final float LONG = Body.end(0, 0.0).length();
   private final Vector3f fist = new Vector3f();
   private final Vector3f turn = new Vector3f();
   private final Vector3f other = new Vector3f();
   private double last = -100.0;
   private final float[] elbow = new float[2];
   private float share = 1.0F;
   double time;

   void out(Body b, Vector3f h, Vector3f l, Style style, Shape shape, Shape shield) {
      if (this.time >= 0.0) {
         Vector3f f = new Vector3f();
         Vector3f t = new Vector3f();
         Vector3f o = new Vector3f();
         if (shape != null && !(style instanceof BowStyle) && !(style instanceof BareStyle)) {
            find(b, h, l, style, shape, shield, f, t, o);
         }

         double gone = this.time - this.last;
         float k = !(gone < 0.0) && !(gone > 6.0) ? (float)(1.0 - Math.exp(-1.1 * gone)) : 1.0F;
         this.share = k;
         this.fist.lerp(f, k);
         this.turn.lerp(t, k);
         this.other.lerp(o, k);
         this.last = this.time;
      }

      h.add(-this.fist.x, -this.fist.y, this.fist.z);
      l.add(-this.other.x, -this.other.y, this.other.z);
      b.weapon.premul(V.exp(new Vector3f(-this.turn.x, -this.turn.y, this.turn.z)));
   }

   private static void find(Body b, Vector3f h, Vector3f l, Style style, Shape shape, Shape shield, Vector3f f, Vector3f t, Vector3f o) {
      List<Clear.Box> body = body(b);
      Vector3f way = new Vector3f();
      Clear.Box plate = null;
      if (shield != null && style.bash != null) {
         float s = shield.size / 0.9F;
         Quaternionf q = turned(b.shield);
         Vector3f at = Body.model(l.x, l.y, l.z).add(q.transform(new Vector3f(0.0F, 0.4F * s, -3.2F * s)));

         for (int i = 0; i < 6; i++) {
            plate = new Clear.Box(new Vector3f(at).add(o), q, new Vector3f(5.8F * s, 7.0F * s, 1.7F * s));
            float worst = 0.0F;
            Vector3f best = new Vector3f();

            for (Clear.Box x : body) {
               float d = plate.deep(x, way);
               if (d > worst) {
                  worst = d;
                  best.set(way);
               }
            }

            if (worst < 0.05F) {
               break;
            }

            o.add(best.mul(worst));
            shorten(o, 3.2F);
         }

         plate = new Clear.Box(new Vector3f(at).add(o), q, new Vector3f(5.8F * s, 7.0F * s, 1.7F * s));
      }

      Vector3f shaft = turned(b.weapon).transform(new Vector3f(-style.shaft.x, -style.shaft.y, style.shaft.z));
      Vector3f hand = Body.model(h.x, h.y, h.z);

      for (int i = 0; i < 6; i++) {
         Vector3f now = V.exp(t).transform(new Vector3f(shaft));
         float worst = 0.0F;
         float far = 0.0F;
         Vector3f best = new Vector3f();

         for (float a = -shape.butt; a <= shape.tip + 0.1F; a++) {
            float along = a - b.slip;
            if (!(Math.abs(along) < 5.0F)) {
               Vector3f p = new Vector3f(now).mul(along).add(hand).add(f);

               for (int k = 0; k <= body.size(); k++) {
                  Clear.Box xx = k < body.size() ? body.get(k) : plate;
                  float d = xx == null ? 0.0F : xx.deep(p, 1.2F, way);
                  if (d > worst) {
                     worst = d;
                     best.set(way);
                     far = along;
                  }
               }
            }
         }

         if (worst < 0.05F) {
            break;
         }

         Vector3f arm = new Vector3f(now).mul(far);
         Vector3f about = new Vector3f(arm).cross(best);
         float lever = about.length();
         float part = V.clamp(lever / 14.0F, 0.0, 0.75);
         f.add(new Vector3f(best).mul(worst * (1.0F - part)));
         if (lever > 1.0F) {
            t.add(about.mul(worst * part / (lever * lever)));
         }

         shorten(f, 3.2F);
         shorten(t, 0.5F);
      }

      reach(b, h, l, style, shape, f, t, o);
      float may = Math.max(0.3F, far(b, h, l, style, shape, f, t, o, 0.0F)) + 0.15F;

      for (float kx = 1.0F; kx > 0.0F; kx -= 0.125F) {
         if (far(b, h, l, style, shape, f, t, o, kx) <= may || kx < 0.2F) {
            float n = kx < 0.2F ? 0.0F : kx;
            f.mul(n);
            t.mul(n);
            o.mul(n);
            break;
         }
      }
   }

   void elbows(Body b) {
      List<Clear.Box> l = List.of(trunk(b, 0.0F), head(b, 0.0F));

      for (int k = 0; k < 2; k++) {
         Vector3f way = b.limb[k].transform(Body.end(k, b.bend[k]));
         if (!(way.lengthSquared() < 1.0F)) {
            way.normalize();
            if (this.time >= 0.0) {
               this.elbow[k] = this.elbow[k] + (swing(b, k, way, l)[0] - this.elbow[k]) * this.share;
            }

            if (Math.abs(this.elbow[k]) > 0.001F) {
               b.limb[k].premul(new Quaternionf().rotationAxis(this.elbow[k], way));
            }
         }
      }
   }

   private static float[] swing(Body b, int k, Vector3f way, List<Clear.Box> l) {
      float best = 0.0F;
      float least = Float.MAX_VALUE;
      float deep = 0.0F;

      for (int i = 0; i <= 24; i++) {
         float a = (i + 1) / 2 * (i % 2 == 0 ? 0.09F : -0.09F);
         float d = fore(b, k, new Quaternionf().rotationAxis(a, way).mul(b.limb[k]), l);
         float c = d * 1.2F + d * d * 0.5F + a * a * 0.8F;
         if (c < least) {
            least = c;
            best = a;
            deep = d;
         }

         if (i == 0 && d == 0.0F) {
            break;
         }
      }

      return new float[]{best, deep};
   }

   private static float far(Body b, Vector3f h, Vector3f l, Style style, Shape shape, Vector3f f, Vector3f t, Vector3f o, float k) {
      Vector3f hand = new Vector3f(h).add(-f.x * k, -f.y * k, f.z * k);
      Vector3f other = new Vector3f(l).add(-o.x * k, -o.y * k, o.z * k);
      if (b.pose.v[12] > 0.9F) {
         other = V.exp(new Vector3f(-t.x, -t.y, t.z).mul(k)).mul(b.weapon).transform(style.second(b.pose, shape)).add(hand);
      }

      float most = 0.0F;

      for (int i = 0; i < 2; i++) {
         Vector3f at = i == 0 ? hand : other;
         Vector3f from = b.trunk.transform(new Vector3f(Body.PIVOT[i][0], Body.PIVOT[i][1] - 12.0F, Body.PIVOT[i][2])).add(0.0F, 12.0F, 0.0F);
         most = Math.max(most, Body.model(at.x, at.y, at.z).distance(from) - LONG);
      }

      return most;
   }

   private static void reach(Body b, Vector3f h, Vector3f l, Style style, Shape shape, Vector3f f, Vector3f t, Vector3f o) {
      List<Clear.Box> chest = List.of(trunk(b, 0.0F));
      Vector3f front = b.trunk.transform(new Vector3f(0.0F, 0.0F, -1.0F));
      boolean both = b.pose.v[12] > 0.9F;
      Quaternionf w = V.exp(new Vector3f(-t.x, -t.y, t.z)).mul(b.weapon);

      for (int i = 0; i < 3; i++) {
         boolean more = false;

         for (int k = 0; k < 2; k++) {
            Vector3f hand = new Vector3f(h).add(-f.x, -f.y, f.z);
            Vector3f at = k == 0 ? hand : (both ? w.transform(style.second(b.pose, shape)).add(hand) : new Vector3f(l).add(-o.x, -o.y, o.z));
            b.arm(k, at);
            Vector3f way = b.limb[k].transform(Body.end(k, b.bend[k]));
            if (!(way.lengthSquared() < 1.0F)) {
               float deep = swing(b, k, way.normalize(), chest)[1];
               if (!(deep < 0.25F)) {
                  more = true;
                  Vector3f give = k != 0 && !both ? o : f;
                  give.add(new Vector3f(front).mul(deep));
                  shorten(give, 3.2F);
               }
            }
         }

         if (!more) {
            return;
         }
      }
   }

   private static float fore(Body b, int k, Quaternionf q, List<Clear.Box> l) {
      Vector3f from = new Vector3f(0.0F, 4.0F, 0.0F);
      Vector3f to = Body.end(k, b.bend[k]);
      Vector3f out = new Vector3f();
      float worst = 0.0F;

      for (int i = 0; i < 4; i++) {
         Vector3f p = q.transform(new Vector3f(from).lerp(to, 0.1F + 0.28F * i)).add(Body.PIVOT[k][0], Body.PIVOT[k][1] - 12.0F, Body.PIVOT[k][2]);
         b.trunk.transform(p).add(0.0F, 12.0F, 0.0F);

         for (Clear.Box x : l) {
            worst = Math.max(worst, x.deep(p, 1.9F, out));
         }
      }

      return worst;
   }

   static float[] deep(Body b) {
      List<Clear.Box> t = List.of(trunk(b, 0.0F));
      List<Clear.Box> h = List.of(head(b, 0.0F));
      return new float[]{fore(b, 0, b.limb[0], t), fore(b, 0, b.limb[0], h), fore(b, 1, b.limb[1], t), fore(b, 1, b.limb[1], h)};
   }

   private static void shorten(Vector3f v, float to) {
      float n = v.length();
      if (n > to) {
         v.mul(to / n);
      }
   }

   private static Quaternionf turned(Quaternionf q) {
      return new Quaternionf(-q.x, -q.y, q.z, q.w);
   }

   private static Clear.Box trunk(Body b, float more) {
      return new Clear.Box(b.trunk.transform(new Vector3f(0.0F, -6.0F, 0.0F)).add(0.0F, 12.0F, 0.0F), b.trunk, new Vector3f(4.2F + more, 6.2F, 2.8F + more));
   }

   private static Clear.Box head(Body b, float more) {
      Quaternionf q = new Quaternionf().rotationX(b.nod);
      return new Clear.Box(
         q.transform(new Vector3f(0.0F, -4.2F, 0.0F)).add(b.trunk.transform(new Vector3f(0.0F, -12.0F, 0.0F))).add(0.0F, 12.0F, 0.0F),
         q,
         new Vector3f(4.2F + more, 4.4F + more, 4.2F + more)
      );
   }

   private static List<Clear.Box> body(Body b) {
      List<Clear.Box> l = new ArrayList<>(6);
      l.add(trunk(b, 0.9F));
      l.add(head(b, 0.4F));
      if (b.walks) {
         for (int k = 2; k < 4; k++) {
            Vector3f knee = b.limb[k].transform(new Vector3f(0.0F, 6.0F, 0.0F)).add(b.hip[k]);
            Vector3f foot = b.limb[k].transform(Body.end(k, b.bend[k])).add(b.hip[k]);
            l.add(new Clear.Box(b.limb[k].transform(new Vector3f(0.0F, 3.0F, 0.0F)).add(b.hip[k]), b.limb[k], new Vector3f(2.4F, 3.0F, 2.4F)));
            Vector3f down = new Vector3f(foot).sub(knee);
            float n = down.length();
            if (n > 0.5F) {
               l.add(
                  new Clear.Box(
                     new Vector3f(foot).add(knee).mul(0.5F),
                     new Quaternionf().rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), down.div(n)),
                     new Vector3f(2.4F, n / 2.0F, 2.4F)
                  )
               );
            }
         }
      }

      return l;
   }

   private record Box(Vector3f at, Quaternionf turn, Vector3f half) {
      float deep(Vector3f p, float r, Vector3f out) {
         Vector3f l = this.turn.transformInverse(new Vector3f(p).sub(this.at));
         float x = this.half.x + r - Math.abs(l.x);
         float y = this.half.y + r - Math.abs(l.y);
         float z = this.half.z + r - Math.abs(l.z);
         if (!(x <= 0.0F) && !(y <= 0.0F) && !(z <= 0.0F)) {
            if (x <= y && x <= z) {
               out.set(Math.signum(l.x), 0.0F, 0.0F);
            } else if (z <= y) {
               out.set(0.0F, 0.0F, Math.signum(l.z));
            } else {
               out.set(0.0F, Math.signum(l.y), 0.0F);
            }

            this.turn.transform(out);
            return Math.min(x, Math.min(y, z));
         } else {
            return 0.0F;
         }
      }

      Vector3f axis(int k) {
         return this.turn.transform(new Vector3f(k == 0 ? 1.0F : 0.0F, k == 1 ? 1.0F : 0.0F, k == 2 ? 1.0F : 0.0F));
      }

      float reach(Vector3f a) {
         return this.half.x * Math.abs(this.axis(0).dot(a)) + this.half.y * Math.abs(this.axis(1).dot(a)) + this.half.z * Math.abs(this.axis(2).dot(a));
      }

      float deep(Clear.Box o, Vector3f out) {
         float least = Float.MAX_VALUE;
         Vector3f way = new Vector3f(this.at).sub(o.at);

         for (int i = 0; i < 15; i++) {
            Vector3f a = i < 3 ? this.axis(i) : (i < 6 ? o.axis(i - 3) : this.axis((i - 6) / 3).cross(o.axis((i - 6) % 3)));
            if (!(a.lengthSquared() < 0.001F)) {
               a.normalize();
               float d = way.dot(a);
               float in = this.reach(a) + o.reach(a) - Math.abs(d);
               if (in <= 0.0F) {
                  return 0.0F;
               }

               if (in < least) {
                  least = in;
                  out.set(a).mul(d < 0.0F ? -1.0F : 1.0F);
               }
            }
         }

         return least;
      }
   }
}
