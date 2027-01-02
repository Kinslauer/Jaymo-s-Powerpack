package com.wope.armorrebalance.core.client;

import net.minecraft.util.Mth;

final class Spring {
   float at;
   float was;
   float speed;
   private final float pull;
   private final float keep;

   Spring(float pull, float keep) {
      this.pull = pull;
      this.keep = keep;
   }

   void tick(float goal) {
      this.tick(goal, this.pull);
   }

   void tick(float goal, float pull) {
      this.tick(goal, pull, this.keep);
   }

   void tick(float goal, float pull, float keep) {
      this.was = this.at;
      this.speed = (this.speed + (goal - this.at) * pull) * keep;
      this.at = this.at + this.speed;
   }

   void set(float v) {
      this.at = this.was = v;
      this.speed = 0.0F;
   }

   float get(float pt) {
      return Mth.lerp(pt, this.was, this.at);
   }
}
