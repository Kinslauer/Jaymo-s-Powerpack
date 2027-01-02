package com.wope.armorrebalance.core.client;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

final class Motion {
   private static final Map<LivingEntity, Motion> ALL = new WeakHashMap<>();
   static final Motion STILL = new Motion();
   final Spring back = new Spring(0.16F, 0.72F);
   final Spring side = new Spring(0.14F, 0.74F);
   final Spring end = new Spring(0.11F, 0.8F);
   final Spring endSide = new Spring(0.1F, 0.82F);
   final Spring front = new Spring(0.24F, 0.66F);
   private int tick = Integer.MIN_VALUE;

   private Motion() {
   }

   static Motion of(LivingEntity e) {
      Motion m = ALL.computeIfAbsent(e, x -> new Motion());
      if (m.tick != e.tickCount) {
         m.step(e);
      }

      return m;
   }

   private void step(LivingEntity e) {
      boolean fresh = this.tick == Integer.MIN_VALUE || Math.abs(e.tickCount - this.tick) > 5;
      this.tick = e.tickCount;
      double dx = e.getX() - e.xo;
      double dy = e.getY() - e.yo;
      double dz = e.getZ() - e.zo;
      if (dx * dx + dy * dy + dz * dz > 16.0) {
         dz = 0.0;
         dy = 0.0;
         dx = 0.0;
      }

      float yaw = e.yBodyRot * (float) (Math.PI / 180.0);
      float s = Mth.sin(yaw);
      float c = Mth.cos(yaw);
      float ahead = (float)(-dx * s + dz * c);
      float right = (float)(-dx * c - dz * s);
      float turn = Mth.wrapDegrees(e.yBodyRot - e.yBodyRotO) * (float) (Math.PI / 180.0);
      float pace = Math.min(1.0F, e.walkAnimation.speed());
      float sway = Mth.sin(e.walkAnimation.position() * 1.33F) * 0.05F * pace;
      float lie = !e.isFallFlying() && !e.isVisuallySwimming() ? 1.0F : 0.1F;
      float goal = Mth.clamp(
            0.05F
               + 0.28F * pace
               + Math.max(0.0F, ahead) * 1.7F
               + Math.max(0.0F, (float)(-dy)) * 1.1F
               - Math.max(0.0F, (float)dy) * 0.3F
               + (e.isCrouching() ? 0.12F : 0.0F)
               + sway,
            0.02F,
            1.45F
         )
         * lie;
      float over = Mth.clamp(right * 0.9F + turn * 0.9F, -0.5F, 0.5F) * lie;
      this.back.tick(goal);
      this.side.tick(over);
      this.front.tick(Mth.clamp(0.03F + Math.max(0.0F, -ahead) * 1.2F + Math.max(0.0F, (float)(-dy)) * 1.1F, 0.0F, 1.3F));
      this.end.tick(Math.min(1.7F, goal * 1.25F + Mth.sin(e.tickCount * 0.13F) * 0.05F * (1.0F + pace)));
      this.endSide.tick(over * 1.4F + Mth.sin(e.tickCount * 0.09F) * 0.04F);
      if (this.back.at < 0.02F) {
         this.back.at = 0.02F;
         this.back.speed = 0.0F;
      }

      if (this.end.at < 0.0F) {
         this.end.at = 0.0F;
         this.end.speed = 0.0F;
      }

      if (this.front.at < 0.0F) {
         this.front.at = 0.0F;
         this.front.speed = 0.0F;
      }

      if (fresh) {
         this.back.set(goal);
         this.side.set(0.0F);
         this.end.set(goal);
         this.endSide.set(0.0F);
      }
   }
}
