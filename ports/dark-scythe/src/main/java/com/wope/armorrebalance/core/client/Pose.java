package com.wope.armorrebalance.core.client;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Pose {
   public static final int HX = 0;
   public static final int HY = 1;
   public static final int HZ = 2;
   public static final int EX = 3;
   public static final int EY = 4;
   public static final int EZ = 5;
   public static final int LX = 6;
   public static final int LY = 7;
   public static final int LZ = 8;
   public static final int KX = 9;
   public static final int KY = 10;
   public static final int KZ = 11;
   public static final int BOTH = 12;
   public static final int GAP = 13;
   public static final int SLIP = 14;
   public static final int LEAN = 15;
   public static final int TWIST = 16;
   public static final int SIDE = 17;
   public static final int HIPS = 18;
   public static final int RO = 19;
   public static final int RU = 20;
   public static final int RA = 21;
   public static final int LO = 22;
   public static final int LU = 23;
   public static final int LA = 24;
   public static final int LIFT = 25;
   public static final int NOD = 26;
   public static final int PITCH = 27;
   public static final int ROLL = 28;
   public static final int TURN = 29;
   public static final int HANG = 30;
   public static final int SEEN = 31;
   public static final int PALM = 32;
   public static final int SIZE = 33;
   final float[] v = new float[33];
   final Quaternionf w = new Quaternionf();
   final Quaternionf o = new Quaternionf();
   private final Vector3f way = new Vector3f(0.0F, 1.0F, 0.0F);
   private final Vector3f edge = new Vector3f(-1.0F, 0.0F, 0.0F);

   public Pose() {
      this.elbow(0.55, -0.45, 0.7);
      this.elbow2(-0.55, -0.5, 0.65);
      this.feet(0.3, 0.0, 0.8, 0.3, 0.0, -0.6);
      this.v[13] = -4.0F;
   }

   public Pose(Pose p) {
      this.set(p);
   }

   public Pose set(Pose p) {
      System.arraycopy(p.v, 0, this.v, 0, 33);
      this.w.set(p.w);
      this.o.set(p.o);
      this.way.set(p.way);
      this.edge.set(p.edge);
      return this;
   }

   private Pose three(int i, double x, double y, double z) {
      this.v[i] = (float)x;
      this.v[i + 1] = (float)y;
      this.v[i + 2] = (float)z;
      return this;
   }

   public Pose hand(double x, double y, double z) {
      return this.three(0, x, y, z);
   }

   public Pose elbow(double x, double y, double z) {
      return this.three(3, x, y, z);
   }

   public Pose free(double x, double y, double z) {
      this.v[12] = 0.0F;
      return this.three(6, x, y, z);
   }

   public Pose elbow2(double x, double y, double z) {
      return this.three(9, x, y, z);
   }

   public Pose both(double gap) {
      this.v[12] = 1.0F;
      this.v[13] = (float)gap;
      this.v[32] = 0.0F;
      return this;
   }

   public Pose palm(double gap, double deep) {
      this.both(gap).v[32] = (float)deep;
      return this;
   }

   public Pose slip(double by) {
      this.v[14] = (float)by;
      return this;
   }

   public float is(int i) {
      return this.v[i];
   }

   public Pose point(double x, double y, double z) {
      this.way.set((float)x, (float)y, (float)z);
      this.w.set(V.blade(this.way, this.edge));
      return this;
   }

   public Pose edge(double x, double y, double z) {
      this.edge.set((float)x, (float)y, (float)z);
      this.w.set(V.blade(this.way, this.edge));
      return this;
   }

   public Pose trunk(double lean, double twist, double side) {
      return this.three(15, lean, twist, side);
   }

   public Pose hips(double to) {
      this.v[18] = (float)to;
      return this;
   }

   public Pose feet(double ro, double ru, double ra, double lo, double lu, double la) {
      this.three(19, ro, ru, ra);
      return this.three(22, lo, lu, la);
   }

   public Pose lift(double by) {
      this.v[25] = (float)by;
      return this;
   }

   public Pose nod(double by) {
      this.v[26] = (float)by;
      return this;
   }

   public Pose body(double pitch, double roll, double turn) {
      return this.three(27, pitch, roll, turn);
   }

   public Pose hang(double by) {
      this.v[30] = (float)by;
      return this;
   }

   public static Pose mix(Pose a, Pose b, float t) {
      Pose p = new Pose(b);
      if (t >= 1.0F) {
         return p;
      } else {
         for (int i = 0; i < 33; i++) {
            p.v[i] = V.mix(t, a.v[i], b.v[i]);
         }

         p.w.set(a.w).slerp(b.w, t);
         p.o.set(a.o).slerp(b.o, t);
         return p;
      }
   }

   static Pose over(Pose a, Pose b, float up, float low) {
      Pose p = new Pose(a);

      for (int i = 0; i < 33; i++) {
         p.v[i] = V.mix(i >= 18 && i != 26 ? low : up, a.v[i], b.v[i]);
      }

      p.w.slerp(b.w, up);
      p.o.slerp(b.o, up);
      return p;
   }

   Pose shields(Pose b, float how) {
      for (int i = 6; i <= 11; i++) {
         this.v[i] = V.mix(how, this.v[i], b.v[i]);
      }

      this.v[12] = this.v[12] * (1.0F - how);
      this.o.slerp(b.o, how);
      return this;
   }

   static Pose past(Pose a, Pose b, float up, float low) {
      Pose p = over(a, b, up, low);
      float far = Math.min(1.5F, 2.0F * (float)Math.acos(Math.min(1.0F, Math.abs(a.w.dot(b.w)))) - 0.7F);
      float out = 4.0F * up * (1.0F - up);
      if (far > 0.0F) {
         p.v[2] = p.v[2] - 3.0F * out * far;
         p.v[8] = p.v[8] - 3.0F * out * far * (1.0F - p.v[12]) * 0.4F;
         p.v[15] = p.v[15] - 0.05F * out * far;
      }

      return p;
   }

   Pose regrips(Pose a, Pose b, float s) {
      if (!(b.v[12] < 0.5F) && (!(a.v[12] > 0.5F) || !(b.v[32] <= 0.0F))) {
         float k = Math.abs(2.0F * s - 1.0F);
         k *= k * (3.0F - 2.0F * k);
         Pose near = s < 0.5F ? a : b;
         this.v[12] = near.v[12] * k;
         this.v[13] = near.v[13];
         this.v[32] = near.v[32];
         return this;
      } else {
         return this;
      }
   }

   public Pose aim(double x, double y, double z, double tilt) {
      Vector3f f = new Vector3f((float)x, (float)y, (float)z).normalize();
      Vector3f r = new Vector3f(-f.z, 0.0F, f.x);
      if (r.lengthSquared() < 1.0E-5) {
         r.set(1.0F, 0.0F, 0.0F);
      }

      r.normalize();
      this.w.setFromNormalized(new Matrix3f(r, new Vector3f(r).cross(f), new Vector3f(f).negate())).rotateZ((float)(-tilt)).normalize();
      return this;
   }

   public Pose way(double az, double el, double roll) {
      double sa = Math.sin(az);
      double ca = Math.cos(az);
      double se = Math.sin(el);
      double ce = Math.cos(el);
      double cr = Math.cos(roll);
      double sr = Math.sin(roll);
      this.way.set((float)(sa * ce), (float)se, (float)(-ca * ce));
      this.edge.set((float)(-ca * cr + sa * se * sr), (float)(-ce * sr), (float)(-sa * cr - ca * se * sr));
      this.w.set(V.blade(this.way, this.edge));
      return this;
   }

   public Pose bow(double az, double el, double lean) {
      Quaternionf q = new Quaternionf().rotateY((float)(-az)).rotateX((float)el).rotateZ((float)(-lean));
      q.transform(this.way.set(0.0F, 1.0F, 0.0F));
      q.transform(this.edge.set(0.0F, 0.0F, -1.0F));
      this.w.set(V.blade(this.way, this.edge));
      return this;
   }

   public Pose shield(double az, double el, double roll) {
      this.o.rotationY((float)(-az)).rotateX((float)el).rotateZ((float)(-roll));
      return this;
   }

   public Pose turned() {
      return this.turned(this.v[16]);
   }

   public Pose turned(double by) {
      Quaternionf q = new Quaternionf().rotateY((float)by);

      for (int i : new int[]{0, 3, 6, 9}) {
         Vector3f p = q.transform(new Vector3f(this.v[i], this.v[i + 1], this.v[i + 2]));
         this.v[i] = p.x;
         this.v[i + 1] = p.y;
         this.v[i + 2] = p.z;
      }

      this.w.premul(q);
      this.o.premul(q);
      q.transform(this.way);
      q.transform(this.edge);
      return this;
   }

   public Pose off(double x, double y, double z, double rx, double ry, double rz) {
      this.v[0] = this.v[0] + (float)x;
      this.v[1] = this.v[1] + (float)y;
      this.v[2] = this.v[2] + (float)z;
      Quaternionf q = V.exp(new Vector3f((float)rx, (float)ry, (float)rz));
      this.w.premul(q);
      q.transform(this.way);
      q.transform(this.edge);
      return this;
   }

   public Pose seen() {
      this.v[31] = 1.0F;
      return this;
   }

   public float get(int i) {
      return this.v[i];
   }

   public Pose add(int i, double by) {
      this.v[i] = this.v[i] + (float)by;
      return this;
   }

   Pose unwind() {
      this.v[27] = V.wrap(this.v[27]);
      this.v[28] = V.wrap(this.v[28]);
      this.v[29] = V.wrap(this.v[29]);
      return this;
   }
}
