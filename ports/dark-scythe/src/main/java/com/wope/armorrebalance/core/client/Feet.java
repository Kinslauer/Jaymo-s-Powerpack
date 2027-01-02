package com.wope.armorrebalance.core.client;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

final class Feet {
   private static final float TWO = (float) (Math.PI * 2);
   final Spring hips = new Spring(0.5F, 0.5F);
   final Spring go = new Spring(0.5F, 0.42F);
   final Spring run = new Spring(0.22F, 0.6F);
   final Spring far = new Spring(0.4F, 0.5F);
   float phase;
   float phaseO;
   private float way;
   private float wayO;
   private float yaw;
   private boolean planted;
   private int step = 99;

   void tick(Fighter.In in, boolean walks, boolean runs, float to, boolean busy) {
      float v = (float)(in.moved.horizontalDistance() / 0.05859375);
      this.wayO = this.way;
      this.phaseO = this.phase;
      if (v > 0.35F) {
         this.way = this.wayO + V.wrap((float)Mth.atan2(in.moved.x, -in.moved.z) - this.wayO);
      }

      if (this.step < 99) {
         this.step++;
      }

      this.run.tick(runs ? 1.0F : 0.0F);
      this.far.tick(V.clamp(1.5 + 1.75 * v, 2.0, 8.8));
      this.go.tick(walks ? 1.0F : 0.0F, walks ? 0.5F : 0.4F);
      if (walks) {
         this.planted = false;
         if (this.go.was < 0.05F) {
            this.phase = this.phaseO = 0.02F + 0.5F * Math.round(this.phase * 2.0F);
            this.far.set(V.clamp(1.5 + 1.75 * v, 2.0, 8.8));
         }

         this.phase = this.phase + v * this.duty(1.0F) / (2.0F * Math.max(2.0F, this.far.at));
         float w = V.wrap(this.way);
         if (Math.abs(w) > 1.9F) {
            w = V.wrap(w - (float) Math.PI);
         }

         this.hips.tick(Mth.clamp(w, -0.75F, 0.75F), 0.3F);
      } else {
         float deg = to * (180.0F / (float)Math.PI);
         if (!this.planted || busy || Math.abs(Mth.wrapDegrees(this.yaw - in.body) - deg) > 26.0F) {
            if (this.planted && !busy) {
               this.step = 0;
            }

            this.yaw = in.body + deg;
            this.planted = true;
         }

         this.hips.tick(Mth.wrapDegrees(this.yaw - in.body) * (float) (Math.PI / 180.0));
         this.hips.at = this.hips.at - in.turned * (float) (Math.PI / 180.0);
      }

      if (this.phase > 64.0F) {
         this.phase -= 64.0F;
         this.phaseO -= 64.0F;
      }
   }

   private float duty(float pt) {
      return Mth.lerp(V.clamp(this.run.get(pt), 0.0, 1.0), 0.54F, 0.37F);
   }

   float going(float pt) {
      return V.clamp(this.go.get(pt), 0.0, 1.0);
   }

   float running(float pt) {
      return V.clamp(this.run.get(pt), 0.0, 1.0);
   }

   float angle(float pt) {
      return Mth.lerp(pt, this.phaseO, this.phase) * (float) (Math.PI * 2);
   }

   float bob(float pt) {
      float r = this.running(pt);
      float p = this.angle(pt) * 2.0F;
      float s = this.duty(pt);
      float k = V.clamp(this.far.get(pt) / 8.0F, 0.0, 1.0);
      float walk = 1.35F + 0.75F * Mth.cos(p);
      float runs = 1.3F + 1.35F * Mth.cos(p - (float) (Math.PI * 2) * s);
      return this.going(pt) * k * Mth.lerp(r, walk, runs);
   }

   private float lift(int k, float pt) {
      float t = (this.step - 1 + pt - (k == 2 ? 0.0F : 3.5F)) / 5.0F;
      return !(t <= 0.0F) && !(t >= 1.0F) ? 1.9F * Mth.sin((float) Math.PI * t) : 0.0F;
   }

   private void path(float u, float pt, Vector3f to) {
      float s = this.duty(pt);
      float f = this.far.get(pt);
      float r = this.running(pt);
      u -= (float)Math.floor(u);
      if (u < s) {
         float a = u / s;
         to.set(f * (1.0F - 2.0F * a), 1.1F * Math.max(0.0F, (a - 0.78F) / 0.22F), 0.0F);
      } else {
         float a = (u - s) / (1.0F - s);
         float m = -2.0F * f * (1.0F - s) / s;
         float h = a * a * (3.0F - 2.0F * a);
         float x = -f + 2.0F * f * h + m * (a * (1.0F - a) * (1.0F - a) - a * a * (1.0F - a));
         float up = Mth.lerp(r, 2.3F, 5.4F) * (float)Math.pow(Math.sin(Math.PI * Math.pow(a, 0.8)), 0.9) * V.clamp(f / 7.0F, 0.4, 1.1)
            + 1.1F * (1.0F - a) * (1.0F - a);
         to.set(x, up, 0.0F);
      }
   }

   Vector3f foot(int k, float pt, Pose p, float loose) {
      int i = k == 2 ? 19 : 22;
      int side = k == 2 ? 1 : -1;
      float g = this.going(pt) * (1.0F - loose);
      Vector3f o = new Vector3f(side * (1.9F + p.v[i]), p.v[i + 1] + this.lift(k, pt), p.v[i + 2]);
      if (g < 0.001F) {
         return o;
      } else {
         Vector3f f = new Vector3f();
         this.path(this.angle(pt) / (float) (Math.PI * 2) + (k == 2 ? 0.0F : 0.5F), pt, f);
         float w = Mth.lerp(pt, this.wayO, this.way) - this.hips.get(pt);
         return o.lerp(new Vector3f(side * 1.8F + Mth.sin(w) * f.x, f.y, Mth.cos(w) * f.x), g);
      }
   }
}
