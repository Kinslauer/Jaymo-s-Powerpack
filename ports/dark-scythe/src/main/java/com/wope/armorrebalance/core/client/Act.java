package com.wope.armorrebalance.core.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Act {
   final Style style;
   public final List<Act.Key> keys = new ArrayList<>();
   public final float len;
   public float hit = -1.0F;
   float from = 1.0F;
   float to = -1.0F;
   float free;
   float hold = 5.0F;
   float back = 11.0F;
   float force = 1.0F;
   boolean wild;
   boolean kicks;
   Vector3f axis;
   float turns;

   Act(Style style, float len, Pose first) {
      this.style = style;
      this.len = this.free = len;
      this.keys.add(new Act.Key(0.0F, new Pose(first), style.eyes(first)));
   }

   public Act key(double at, Consumer<Pose> change) {
      Pose p = new Pose(this.keys.get(this.keys.size() - 1).pose);
      change.accept(p);
      this.keys.add(new Act.Key((float)at, p, this.style.eyes(p)));
      return this;
   }

   public Act eye(Consumer<Pose> change) {
      change.accept(this.keys.get(this.keys.size() - 1).eye);
      return this;
   }

   /** What one sees of a pose of an act that is made already. */
   public Act look(int key, Consumer<Pose> change) {
      change.accept(this.keys.get(key).eye);
      return this;
   }

   /** Both hands in one's own view all the way through, for an act of bare hands. */
   Act hands() {
      this.keys.forEach(k -> k.eye.seen());
      return this;
   }

   public Act same() {
      this.keys.get(this.keys.size() - 1).eye.set(this.keys.get(this.keys.size() - 2).eye);
      return this;
   }

   public Act hits(double at, double from, double to, double force) {
      this.hit = (float)at;
      this.from = (float)from;
      this.to = (float)to;
      this.force = (float)force;
      this.free = Math.min(this.len, (float)at + 3.0F);
      return this;
   }

   public Act rests(double hold, double back) {
      this.hold = (float)hold;
      this.back = (float)back;
      return this;
   }

   public Act free(double at) {
      this.free = (float)at;
      return this;
   }

   public Act wild() {
      this.wild = true;
      return this;
   }

   public Act kicks() {
      this.kicks = this.wild = true;
      this.from = 1.0F;
      this.to = 0.0F;
      return this;
   }

   public Act whirls(double x, double y, double z, double turns) {
      this.axis = new Vector3f((float)x, (float)y, (float)z).normalize();
      this.turns = (float)turns;
      return this;
   }

   public Pose last() {
      return this.keys.get(this.keys.size() - 1).pose;
   }

   Act.Key winds() {
      Act.Key k = this.keys.get(this.keys.size() > 1 ? 1 : 0);

      for (Act.Key n : this.keys) {
         if (n.at > 0.0F && n.at <= Math.min(this.from + 0.3F, this.hit)) {
            k = n;
         }
      }

      return k;
   }

   private static Pose of(Act.Key k, boolean eye) {
      return eye ? k.eye : k.pose;
   }

   public Pose at(float t, Pose start, boolean eye) {
      int n = this.keys.size();
      int i = 0;

      while (i < n - 2 && t > this.keys.get(i + 1).at) {
         i++;
      }

      Act.Key a = this.keys.get(i);
      Act.Key b = this.keys.get(i + 1);
      Pose pa = i == 0 ? start : of(a, eye);
      Pose pb = of(b, eye);
      Pose before = i == 0 ? null : (i == 1 ? start : of(this.keys.get(i - 1), eye));
      Pose after = i + 2 < n ? of(this.keys.get(i + 2), eye) : null;
      float d = b.at - a.at;
      float d0 = i == 0 ? 0.0F : a.at - this.keys.get(i - 1).at;
      float d2 = after == null ? 0.0F : this.keys.get(i + 2).at - b.at;
      float u = V.clamp((t - a.at) / d, 0.0, 1.0);
      float h2 = u * u * (3.0F - 2.0F * u);
      float g1 = u * (1.0F - u) * (1.0F - u) * d;
      float g2 = -u * u * (1.0F - u) * d;
      Pose p = new Pose(pb);

      for (int j = 0; j < 33; j++) {
         float x = pa.v[j];
         float y = pb.v[j];
         float s = (y - x) / d;
         float m1 = before == null ? 0.0F : slope((x - before.v[j]) / d0, s, d0, d);
         float m2 = after == null ? 0.0F : slope(s, (after.v[j] - y) / d2, d, d2);
         p.v[j] = x + (y - x) * h2 + m1 * g1 + m2 * g2;
      }

      turn(p.w, before == null ? null : before.w, pa.w, pb.w, after == null ? null : after.w, d0, d, d2, h2, g1, g2);
      turn(p.o, before == null ? null : before.o, pa.o, pb.o, after == null ? null : after.o, d0, d, d2, h2, g1, g2);
      return p;
   }

   private static void turn(
      Quaternionf to, Quaternionf before, Quaternionf a, Quaternionf b, Quaternionf after, float d0, float d, float d2, float h2, float g1, float g2
   ) {
      Vector3f s = by(a, b, d);
      Vector3f m1 = new Vector3f();
      Vector3f m2 = new Vector3f();
      if (before != null) {
         m1 = slope(by(before, a, d0), s, d0, d);
      }

      if (after != null) {
         m2 = slope(s, by(b, after, d2), d, d2);
      }

      to.set(a).mul(V.exp(new Vector3f(s).mul(d * h2).add(m1.mul(g1)).add(m2.mul(g2)))).normalize();
   }

   private static float slope(float a, float b, float da, float db) {
      if (a * b <= 0.0F) {
         return 0.0F;
      } else {
         float m = (a * db + b * da) / (da + db);
         float most = 3.0F * Math.min(Math.abs(a), Math.abs(b));
         return Math.abs(m) > most ? Math.signum(m) * most : m;
      }
   }

   private static Vector3f slope(Vector3f a, Vector3f b, float da, float db) {
      if (a.dot(b) <= 0.0F) {
         return new Vector3f();
      } else {
         Vector3f m = new Vector3f(a).mul(db).add(new Vector3f(b).mul(da)).div(da + db);
         float most = 3.0F * Math.min(a.length(), b.length());
         return m.length() > most ? m.normalize(most) : m;
      }
   }

   private static Vector3f by(Quaternionf a, Quaternionf b, float d) {
      return V.log(new Quaternionf(a).conjugate().mul(b)).div(d);
   }

   public record Key(float at, Pose pose, Pose eye) {
   }
}
