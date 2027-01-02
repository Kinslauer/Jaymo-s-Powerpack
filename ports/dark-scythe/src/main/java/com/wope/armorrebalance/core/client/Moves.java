package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.Tricks;
import com.wope.armorrebalance.core.mixin.client.PlayerAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** The somersault in the air and the slide on the run. */
public final class Moves {
   private static boolean sneaked;
   private static boolean jumped;
   private static int hops;
   private static int air;
   private static int slide = 99;
   private static Vec3 way = Vec3.ZERO;

   private Moves() {
   }

   private static boolean may(LocalPlayer p) {
      Fighter f = Fighters.of(p);
      return f != null
         && f.last.armed
         && Core.agile(p)
         && !p.isPassenger()
         && !p.isInWater()
         && !p.isInLava()
         && !p.onClimbable()
         && !p.getAbilities().flying
         && !p.isFallFlying()
         && !p.isSpectator()
         && !p.isSleeping();
   }

   /** What the one who plays asks of their legs this tick, and what comes of it. */
   public static void walk(LocalPlayer p, Moves.Walk in) {
      boolean sneak = in.sneaks && !sneaked;
      boolean jump = in.jumps && !jumped;
      sneaked = in.sneaks;
      jumped = in.jumps;
      if (slide < 99) {
         slide++;
      }

      if (!may(p)) {
         air = 0;
         slide = 99;
         return;
      }

      if (p.onGround()) {
         air = 0;
         hops = 1;
      } else {
         air++;
      }

      Fighter f = Fighters.of(p);
      if (Strikes.gathering()) {
         in.ahead *= 0.5F;
         in.aside *= 0.5F;
         p.setSprinting(false);
      } else if (f.striking() && f.blow.code >= 0 && f.blow.code != 25 && f.blow.code != 20 && f.blow.t < f.blow.act.free && p.onGround()) {
         in.ahead *= 0.6F;
         in.aside *= 0.6F;
      }

      if (slide < Fighter.SLIDE_TIME) {
         slides(p, in);
      } else if (sneak && p.isSprinting() && p.onGround() && f.style.slide != null && Settings.allows(Settings.SLIDE) && slide > 21 && !p.isUsingItem()) {
         Vec3 v = p.getDeltaMovement().multiply(1.0, 0.0, 1.0);
         way = v.lengthSqr() < 1.0E-4 ? V.ahead(p.getYRot()) : v.normalize();
         slide = 0;
         Fighters.does(p, 1, way.x, way.z);
         slides(p, in);
      }

      if (jump && air >= 3) {
         hop(p, in, f);
      }
   }

   private static Vec3 wants(LocalPlayer p, Moves.Walk in) {
      Vec3 ahead = V.ahead(p.getYRot());
      Vec3 left = new Vec3(ahead.z, 0.0, -ahead.x);
      Vec3 d = ahead.scale(Math.signum(in.ahead)).add(left.scale(Math.signum(in.aside)));
      return d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize();
   }

   private static void slides(LocalPlayer p, Moves.Walk in) {
      boolean jumps = in.jumps;
      in.ahead = in.aside = 0.0F;
      in.sneaks = false;
      if ((slide <= 1 || !p.horizontalCollision) && air <= 5 && !jumps) {
         double v = Tricks.slide(slide);
         p.setDeltaMovement(way.x * v, p.getDeltaMovement().y, way.z * v);
      } else {
         slide = 90;
         Fighter f = Fighters.of(p);
         if (f != null) {
            f.ends();
         }
      }
   }

   private static void hop(LocalPlayer p, Moves.Walk in, Fighter f) {
      if (hops <= 0
         || f.style.hop == null
         || !Settings.allows(Settings.HOP)
         || p.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER)
         || p.getAbilities().mayfly && ((PlayerAccess)p).darkscythe$twice() > 0) {
         return;
      }

      hops--;
      Vec3 d = wants(p, in);
      Vec3 v = p.getDeltaMovement();
      boolean up = d == Vec3.ZERO;
      double fast = Math.max(0.36, v.x * d.x + v.z * d.z);
      p.setDeltaMovement(up ? v.x * 0.4 : d.x * fast, 0.5, up ? v.z * 0.4 : d.z * fast);
      p.needsSync = true;
      p.resetFallDistance();
      Fighters.does(p, 0, d.x, d.z);
   }

   /** Is the next jump in the air ours. */
   public static boolean hops(LocalPlayer p) {
      return may(p) && hops > 0 && Settings.allows(Settings.HOP);
   }

   /** Which way the keys say to go: ahead and aside are what the game makes of them, left and ahead above nothing. */
   public static final class Walk {
      public float ahead;
      public float aside;
      public boolean jumps;
      public boolean sneaks;
   }
}
