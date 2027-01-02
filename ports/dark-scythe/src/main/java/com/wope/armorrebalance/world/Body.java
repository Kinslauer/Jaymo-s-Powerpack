package com.wope.armorrebalance.world;

import com.wope.armorrebalance.world.client.Motion;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** How a creature stands at a moment, and where blows find it: in one box, as the game does it. */
public final class Body {
   private Body() {
   }

   public static Motion.Frame frame(Foe e, Motion m, float t, float clock, String over, float how) {
      String doing = e.isDeadOrDying() ? "die" : (e.now() == null ? null : e.now().id);
      float tick = e.isDeadOrDying() ? e.deathTime - 1 + t : e.step() - 1 + t;
      Motion.Clip c = doing == null ? null : m.clips.get(doing);
      boolean first = c != null && !e.isDeadOrDying() && tick < Math.max(0.05F, c.in) && (c.in < 0.5F || e.tickCount - e.step() < 3);
      Motion.Frame f = first
         ? m.at(c, Math.max(0.0F, tick))
         : m.live(
            clock,
            Mth.lerp(t, e.paceO, e.pace),
            Mth.lerp(t, e.walkedO, e.walked),
            over,
            how,
            doing,
            Math.max(0.0F, tick),
            e.was == null ? null : e.was.id,
            e.wasTick - 1 + t,
            e.since - 1 + t
         );
      if (!e.isDeadOrDying()) {
         float k = e.now() == null ? 1.0F : 0.25F;
         float yaw = Mth.wrapDegrees(Mth.rotLerp(t, e.yHeadRotO, e.yHeadRot) - Mth.rotLerp(t, e.yBodyRotO, e.yBodyRot));
         f.turn("head", -Mth.lerp(t, e.xRotO, e.getXRot()) * k, -Mth.clamp(yaw, -60.0F, 60.0F) * k, 0.0F);
         if (e.hurtTime > 0) {
            float h = (e.hurtTime - t) / 10.0F;
            f.turn("chest", 9.0F * h * h, 0.0F, (e.getId() & 1) == 0 ? 5.0F * h * h : -5.0F * h * h);
         }
      }

      e.poses(f, t);
      return f;
   }

   public static float clock(Foe e, float t) {
      return e.tickCount + t + e.getId() * 13 % 97;
   }

   public static List<LivingEntity> within(Level l, AABB box, Predicate<LivingEntity> which) {
      return new ArrayList<>(l.getEntitiesOfClass(LivingEntity.class, box, which));
   }

   public static List<Entity> parts(LivingEntity e) {
      return List.of(e);
   }

   public static Vec3 nearest(AABB b, Vec3 to) {
      return new Vec3(Mth.clamp(to.x, b.minX, b.maxX), Mth.clamp(to.y, b.minY, b.maxY), Mth.clamp(to.z, b.minZ, b.maxZ));
   }

   public static double away(LivingEntity e, Vec3 from) {
      return nearest(e.getBoundingBox(), from).distanceTo(from);
   }
}
