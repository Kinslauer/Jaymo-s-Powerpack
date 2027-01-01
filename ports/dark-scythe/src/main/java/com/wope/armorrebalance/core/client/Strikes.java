package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.combat.Fights;
import com.wope.armorrebalance.combat.Net;
import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Blow;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.Moveset;
import com.wope.armorrebalance.world.Foe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public final class Strikes {
   private static boolean ours;
   private static boolean gathers;
   private static int held;
   private static int wanted;

   private Strikes() {
   }

   static Fighter ready(LocalPlayer p) {
      Fighter f = p == null ? null : Fighters.free(p);
      return f != null && f.last.armed && !f.last.lies && (Core.armed(p) || Core.fists(p)) && !p.isSpectator() ? f : null;
   }

   public static boolean press(Minecraft mc) {
      LocalPlayer p = mc.player;
      Fighter f = ready(p);
      if (f != null && !p.isHandsBusy() && Arms.moves(p) != null) {
         if (mc.hitResult != null && mc.hitResult.getType() == Type.BLOCK && !near(p)) {
            return false;
         } else if (Controls.cancelled(mc)) {
            return true;
         } else {
            if (mc.hitResult == null || mc.hitResult.getType() == Type.MISS) {
               Controls.empty(p);
            }

            ours = true;
            held = 0;
            if (f.may()) {
               strike(p, f, f.next());
            } else {
               wanted = 5;
            }

            return true;
         }
      } else {
         return false;
      }
   }

   public static boolean holds(Minecraft mc, boolean down) {
      if (!ours) {
         return false;
      } else {
         LocalPlayer p = mc.player;
         Fighter f = ready(p);
         if (f == null) {
            gathers = false;
            ours = false;
            return false;
         } else if (down) {
            held++;
            if (!gathers
               && held > 5
               && f.style.heavy != null
               && Arms.moves(p) != null
               && Arms.moves(p).heavy() != null
               && f.may()
               && wanted == 0
               && Breath.can()
               && f.rolled >= 10) {
               gathers = true;
               Fighters.does(p, 7, 0.0, 0.0);
            }

            return true;
         } else {
            ours = false;
            if (gathers) {
               gathers = false;
               if (f.gathered >= 4) {
                  Breath.use(p, 24.0F);
                  strike(p, f, 23);
               } else {
                  Fighters.does(p, 8, 0.0, 0.0);
               }
            }

            return false;
         }
      }
   }

   static void drop() {
      gathers = false;
      ours = false;
      wanted = 0;
   }

   static boolean gathering() {
      return gathers;
   }

   public static void tick() {
      if (wanted > 0) {
         wanted--;
         LocalPlayer p = Minecraft.getInstance().player;
         Fighter f = ready(p);
         if (f != null && f.may() && !p.isUsingItem()) {
            wanted = 0;
            strike(p, f, f.next());
         }
      }
   }

   static void strike(LocalPlayer p, Fighter f, int code) {
      Vec3 ahead = V.ahead(p.getYRot());
      Fighters.does(p, 100 + code, ahead.x, ahead.z);
      p.getMainHandItem().onEntitySwing(p);
      if (p.onGround() && !p.isPassenger() && code != 21) {
         Moveset m = Arms.moves(p);
         Blow b = m == null ? null : m.of(code);
         double keep = 1.25 + (b == null ? 0.0 : 0.5 * b.far());
         Entity t = nearest(p, 4.6, 40.0);
         double push = code != 20 && code != 23 ? 0.12 : 0.34;
         if (t != null && p.input.forwardImpulse >= 0.0F) {
            Vec3 d = t.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
            double gap = d.length() - (t.getBbWidth() + p.getBbWidth()) / 2.0F;
            push = Math.min(Math.max(0.0, gap - keep) * 0.45, code != 23 && code != 20 ? 0.44 : 0.62);
            ahead = d.normalize();
         } else if (p.input.forwardImpulse <= 0.0F) {
            push = 0.0;
         }

         if (push > 0.0) {
            p.setDeltaMovement(p.getDeltaMovement().add(ahead.scale(push)));
         }
      }
   }

   private static double reach(LocalPlayer p, Blow b) {
      return p.entityInteractionRange() + b.far();
   }

   private static boolean near(LocalPlayer p) {
      return Core.fists(p) ? nearest(p, 3.0, 30.0) != null : nearest(p, 4.2, 60.0) != null;
   }

   private static Entity nearest(LocalPlayer p, double far, double wide) {
      Entity best = null;
      double least = far;

      for (LivingEntity whole : com.wope.armorrebalance.world.Body.within(
         p.level(), p.getBoundingBox().inflate(far), ex -> Foes.is(p, ex) || ex == p.getLastHurtMob() && Foes.swept(p, ex)
      )) {
         for (Entity e : com.wope.armorrebalance.world.Body.parts(whole)) {
            double d = away(p.getEyePosition(), e);
            if (d < least && aside(p, e) <= wide && Fights.sees(p, e)) {
               least = d;
               best = e;
            }
         }
      }

      return best;
   }

   private static double away(Vec3 eye, Entity e) {
      AABB b = e.getBoundingBox();
      return new Vec3(Mth.clamp(eye.x, b.minX, b.maxX), Mth.clamp(eye.y, b.minY, b.maxY), Mth.clamp(eye.z, b.minZ, b.maxZ)).distanceTo(eye);
   }

   private static double aside(LocalPlayer p, Entity e) {
      Vec3 d = e.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
      double far = d.length();
      double half = e.getBbWidth() / 2.0F + 0.1;
      return far <= half + 0.3 ? 0.0 : Math.max(0.0, Math.abs(Mth.wrapDegrees(V.yaw(d) - p.getYRot())) - Math.toDegrees(Math.atan2(half, far)));
   }

   static void meets(LocalPlayer p, Fighter f) {
      Moveset m = Arms.moves(p);
      int code = f.blow.code;
      Blow b = m == null ? null : m.of(code);
      if (b != null) {
         double reach = reach(p, b);
         Vec3 eye = p.getEyePosition();
         Vec3 look = p.getViewVector(1.0F);
         Vec3 end = eye.add(look.scale(reach));
         List<Entity> met = new ArrayList<>();
         EntityHitResult hit = ProjectileUtil.getEntityHitResult(
            p,
            eye,
            end,
            p.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
            ex -> !ex.isSpectator() && ex.isPickable() && ex != p.getVehicle(),
            reach * reach
         );
         if (hit != null && Fights.sees(p, hit.getEntity())) {
            met.add(hit.getEntity());
         }

         Entity first = met.isEmpty() ? null : com.wope.armorrebalance.world.Body.whole(met.get(0));
         double pitch = p.getXRot();
         List<Entity> others = new ArrayList<>();

         for (LivingEntity whole : com.wope.armorrebalance.world.Body.within(
            p.level(), p.getBoundingBox().inflate(reach + 0.5), ex -> ex != first && Foes.swept(p, ex)
         )) {
            com.wope.armorrebalance.world.Body.parts(whole).stream().filter(ex -> {
               if (!(away(eye, ex) > reach) && !(aside(p, ex) > b.wide())) {
                  double far = Math.max(0.6, ex.position().subtract(p.position()).horizontalDistance());
                  double up = Math.toDegrees(Math.atan2(ex.getBoundingBox().maxY - eye.y, far));
                  double down = Math.toDegrees(Math.atan2(ex.getY() - eye.y, far));
                  return -pitch <= up + 30.0 && -pitch >= down - 30.0 && Fights.sees(p, ex);
               } else {
                  return false;
               }
            }).min(Comparator.comparingDouble(ex -> away(eye, ex) + aside(p, ex) * 0.02)).ifPresent(others::add);
         }

         others.sort(Comparator.comparingDouble(ex -> away(eye, ex) + aside(p, ex) * 0.02));
         met.addAll(others);
         if (m == Moveset.FISTS && met.size() > 1) {
            met.subList(1, met.size()).clear();
         }

         if (!met.isEmpty()) {
            int n = Math.min(met.size(), 8);
            int[] ids = new int[n];

            for (int i = 0; i < n; i++) {
               ids[i] = met.get(i).getId();
            }

            Net.meets(code, ids);
            met.removeIf(ex -> com.wope.armorrebalance.world.Body.whole(ex) instanceof Foe w && !w.meets(p));
            if (!met.isEmpty()) {
               Entity at = met.get(0);
               if (com.wope.armorrebalance.world.Body.whole(at) instanceof LivingEntity || met.size() > 1) {
                  f.meets();
               }

               if (com.wope.armorrebalance.world.Body.whole(at) instanceof LivingEntity e) {
                  p.setLastHurtMob(e);
                  Marks.blow(p, e, at, b.hurt(), m.strong(code));
               }
            }
         }
      }
   }

   static void sound(LivingEntity at, Blow.Hurt h, boolean strong) {
      Fighters.play(at, switch (h) {
         case SLASH -> SoundEvents.PLAYER_ATTACK_STRONG;
         case PIERCE -> SoundEvents.TRIDENT_HIT;
         case BLUNT -> SoundEvents.PLAYER_ATTACK_KNOCKBACK;
      }, strong ? 0.9F : 0.5F, strong ? 0.75F : 1.1F);
   }
}
