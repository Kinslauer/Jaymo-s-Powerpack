package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.gear.Shape;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Body {
   static final float[][] PIVOT = new float[][]{{-5.0F, 2.0F, 0.0F}, {5.0F, 2.0F, 0.0F}, {-1.9F, 12.0F, 0.0F}, {1.9F, 12.0F, 0.0F}};
   static final float WAIST = 12.0F;
   final Quaternionf trunk = new Quaternionf();
   final Quaternionf whole = new Quaternionf();
   final Quaternionf weapon = new Quaternionf();
   final Quaternionf shield = new Quaternionf();
   final Quaternionf[] limb = new Quaternionf[]{new Quaternionf(), new Quaternionf(), new Quaternionf(), new Quaternionf()};
   final float[] bend = new float[4];
   final Vector3f[] hip = new Vector3f[]{null, null, new Vector3f(), new Vector3f()};
   final Vector3f fist;
   final Vector3f other;
   float missed;
   float short_;
   final float rise;
   final float nod;
   final float slip;
   final Pose pose;
   boolean walks;

   static Vector3f model(float x, float y, float z) {
      return new Vector3f(-x, 24.0F - y, z);
   }

   static Vector3f own(Vector3f m) {
      return new Vector3f(-m.x, 24.0F - m.y, m.z);
   }

   Body(Pose p, Feet feet, Style style, Shape shape, float pt, float down, float side, float loose) {
      this(p, feet, style, shape, null, null, pt, down, side, loose);
   }

   Body(Pose p, Feet feet, Style style, Shape shape, Shape wall, Clear clear, float pt, float down, float side, float loose) {
      this.pose = p;
      float[] v = p.v;
      Quaternionf aim = new Quaternionf().rotateY(-side).rotateX(-down);
      Vector3f h = new Vector3f(v[0], v[1], v[2]);
      Vector3f l = new Vector3f(v[6], v[7], v[8]);
      this.weapon.set(p.w);
      this.shield.set(p.o);
      if (down != 0.0F || side != 0.0F) {
         aim.transform(h.sub(0.0F, 21.0F, 0.0F)).add(0.0F, 21.0F, 0.0F);
         aim.transform(l.sub(0.0F, 21.0F, 0.0F)).add(0.0F, 21.0F, 0.0F);
         this.weapon.premul(aim);
         this.shield.premul(aim);
      }

      this.trunk.rotationYXZ(-(v[16] - side * 0.6F), v[15] + down * 0.3F, -v[17]);
      this.slip = v[14];
      this.nod = v[26];
      this.rise = v[25] - (feet == null ? 0.0F : feet.bob(pt) * (1.0F - loose));
      this.whole.rotateY(-v[29]).rotateZ(-v[28]).rotateX(-v[27]);
      if (feet != null) {
         this.legs(feet, pt, loose);
      }

      this.walks = feet != null;
      if (clear != null) {
         clear.out(this, h, l, style, shape, wall);
      }

      this.arm(0, h, new Vector3f(v[3], v[4], v[5]));
      this.fist = this.tip(0);
      this.short_ = this.fist.distance(h);
      float both = V.clamp(v[12], 0.0, 1.0);
      if (both > 0.0F) {
         l.lerp(this.weapon.transform(style.second(p, shape)).add(this.fist), both);
      }

      this.arm(1, l, new Vector3f(v[9], v[10], v[11]));
      if (clear != null) {
         clear.elbows(this);
      }

      this.other = this.tip(1);
      this.missed = both > 0.98F ? this.other.distance(l) : 0.0F;
   }

   private void legs(Feet feet, float pt, float loose) {
      float[] v = this.pose.v;
      float hips = feet.hips.get(pt);
      float c = Mth.cos(hips);
      float s = Mth.sin(hips);
      float ground = this.rise * (1.0F - V.clamp(v[30], 0.0, 1.0));

      for (int k = 2; k < 4; k++) {
         int d = k == 2 ? 1 : -1;
         Vector3f f = feet.foot(k, pt, this.pose, loose);
         this.hip[k].set(-d * 1.9F * c, 12.0F, d * 1.9F * s);
         Vector3f to = model(f.x * c + f.z * s, Math.max(f.y, 0.0F) - ground, f.x * s - f.z * c).sub(this.hip[k]);
         this.bend[k] = solve(k, to, new Vector3f(-(d * 0.16F * c + s), 0.0F, d * 0.16F * s - c), this.limb[k]);
      }
   }

   Vector3f shoulder(int k) {
      return this.trunk.transform(new Vector3f(PIVOT[k][0], PIVOT[k][1] - 12.0F, PIVOT[k][2])).add(0.0F, 12.0F, 0.0F);
   }

   void arm(int k, Vector3f at) {
      int e = k == 0 ? 3 : 9;
      this.arm(k, at, new Vector3f(this.pose.v[e], this.pose.v[e + 1], this.pose.v[e + 2]));
   }

   private void arm(int k, Vector3f at, Vector3f elbow) {
      float[] p = PIVOT[k];
      Vector3f to = model(at.x, at.y, at.z);
      Vector3f s = new Vector3f(-elbow.x, -elbow.y, elbow.z);
      this.trunk.transformInverse(to.sub(0.0F, 12.0F, 0.0F)).add(0.0F, 12.0F, 0.0F);
      this.trunk.transformInverse(s);
      this.bend[k] = solve(k, to.sub(p[0], p[1], p[2]), s, this.limb[k]);
   }

   static Vector3f end(int k, double bend) {
      double j = k < 2 ? 4.0 : 6.0;
      double b = k < 2 ? 5.0 : 6.0;
      double a = k < 2 ? -bend : bend;
      double e = a > 0.0 ? -2.0 : 2.0;
      double s = Math.sin(a);
      double c = Math.cos(a);
      return new Vector3f(0.0F, (float)(j + b * c + e * s), (float)(e + b * s - e * c));
   }

   static float solve(int k, Vector3f d, Vector3f s, Quaternionf q) {
      double far = d.length();
      double lo = 0.0;
      double hi = 2.45;

      for (int i = 0; i < 16; i++) {
         double m = (lo + hi) / 2.0;
         if (end(k, m).length() > far) {
            lo = m;
         } else {
            hi = m;
         }
      }

      float bend = (float)((lo + hi) / 2.0);
      Vector3f t = end(k, bend);
      Vector3f w = far < 0.001 ? new Vector3f(0.0F, 1.0F, 0.0F) : new Vector3f(d).normalize();
      s.sub(new Vector3f(w).mul(s.dot(w)));
      if (s.lengthSquared() < 1.0E-6) {
         s.set(0.0F, 0.0F, -1.0F).sub(new Vector3f(w).mul(-w.z));
      }

      s.normalize();
      if (k >= 2) {
         s.negate();
      }

      q.setFromNormalized(new Matrix3f(new Vector3f(w).cross(s), w, s)).normalize().rotateX((float)(-Math.atan2(t.z, t.y)));
      return bend;
   }

   Vector3f on(Style s, float along, float out) {
      return this.weapon.transform(new Vector3f(s.shaft).mul(along - this.slip).add(out, 0.0F, 0.0F)).add(this.fist);
   }

   private Vector3f tip(int k) {
      float[] p = PIVOT[k];
      Vector3f t = this.limb[k].transform(end(k, this.bend[k])).add(p[0], p[1], p[2]);
      this.trunk.transform(t.sub(0.0F, 12.0F, 0.0F)).add(0.0F, 12.0F, 0.0F);
      return own(t);
   }

   Quaternionf placed(int k, Vector3f at) {
      if (k > 1) {
         at.set(this.hip[k]);
         return new Quaternionf(this.limb[k]);
      } else {
         at.set(PIVOT[k][0], PIVOT[k][1] - 12.0F, PIVOT[k][2]);
         this.trunk.transform(at).add(0.0F, 12.0F, 0.0F);
         return new Quaternionf(this.trunk).mul(this.limb[k]);
      }
   }

   float bent(int k) {
      return k < 2 ? -this.bend[k] : this.bend[k];
   }
}
