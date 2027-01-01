package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.Tricks;
import com.wope.armorrebalance.core.VanillaAccess;
import com.wope.armorrebalance.core.skill.Hints;
import com.wope.armorrebalance.core.skill.Skills;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.phys.Vec3;

public final class Moves {
   static final KeyMapping DODGE = Controls.dodge();
   private static final Field TWICE = VanillaAccess.findField(Player.class, "jumpTriggerTime");
   private static boolean sneaked;
   private static boolean jumped;
   private static boolean posed;
   private static int hops;
   private static int air;
   private static int slide = 99;
   private static int bash = 99;
   private static int roll = 99;
   private static int asked;
   private static Vec3 way = Vec3.ZERO;
   private static Vec3 rolls = Vec3.ZERO;

   private Moves() {
   }

   private static List<Hints.Line> hints(Player p) {
      Fighter f = Fighters.free(p);
      return f != null && f.style != null && f.style.roll != null && Core.armed(p) && Settings.allows(Settings.DODGE)
         ? List.of(Hints.common("dodge", DODGE.getName()))
         : List.of();
   }

   private static boolean may(LocalPlayer p) {
      return Core.agile(p) && stands(p);
   }

   private static boolean stands(LocalPlayer p) {
      Fighter f = Fighters.free(p);
      return f != null
         && f.last.armed
         && !p.isPassenger()
         && !p.isInWater()
         && !p.isInLava()
         && !p.onClimbable()
         && !p.getAbilities().flying
         && !p.isFallFlying()
         && !p.isSpectator()
         && !p.isSleeping();
   }

   public static void walk(Player player, Input in) {
      if (player instanceof LocalPlayer p && p == Minecraft.getInstance().player) {
         boolean sneak = in.shiftKeyDown && !sneaked;
         boolean jump = in.jumping && !jumped;
         sneaked = in.shiftKeyDown;
         jumped = in.jumping;
         if (slide < 99) {
            slide++;
         }

         if (roll < 99) {
            roll++;
         }

         if (asked > 0) {
            asked--;
         }

         if (!may(p)) {
            low(p, false);
            asked = 0;
            air = 0;
            roll = 99;
            slide = 99;
            if (Core.guards(p) && Core.bears(p) && stands(p)) {
               in.forwardImpulse *= 2.6F;
               in.leftImpulse *= 2.6F;
            }
         } else {
            if (p.onGround()) {
               air = 0;
               hops = 1;
            } else {
               air++;
            }

            Fighter f = Fighters.free(p);
            if (Core.guards(p)) {
               in.forwardImpulse *= 2.6F;
               in.leftImpulse *= 2.6F;
            } else if (Strikes.gathering()) {
               in.forwardImpulse *= 0.5F;
               in.leftImpulse *= 0.5F;
               p.setSprinting(false);
            } else if (f.striking() && f.blow.code >= 0 && f.blow.code != 25 && f.blow.code != 20 && f.blow.t < f.blow.act.free && p.onGround()) {
               in.forwardImpulse *= 0.6F;
               in.leftImpulse *= 0.6F;
            }

            if (asked > 0 && roll > 11 && slide > 18 && air < 3) {
               asked = 0;
               dodge(p, in);
            }

            if (roll < 10) {
               rolls(p, in);
            } else if (slide < 18) {
               slides(p, in);
            } else if (sneak && p.isSprinting() && p.onGround() && f.style.slide != null && Settings.allows(Settings.SLIDE) && slide > 21 && !p.isUsingItem()) {
               Vec3 v = p.getDeltaMovement().multiply(1.0, 0.0, 1.0);
               way = v.lengthSqr() < 1.0E-4 ? V.ahead(p.getYRot()) : v.normalize();
               slide = 0;
               low(p, true);
               Fighters.does(p, 1, way.x, way.z);
               slides(p, in);
            } else {
               low(p, false);
            }

            if (jump && air >= 3 && roll >= 10) {
               hop(p, in, f);
            }
         }
      }
   }

   public static void keys() {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      if (p != null && !mc.isPaused()) {
         while (DODGE.consumeClick()) {
            asked = 6;
         }

         if (bash < 99) {
            bash++;
         }

         Fighter f = Fighters.free(p);
         if (f != null && may(p) && Core.guards(p)) {
            boolean hit = false;

            while (mc.options.keyAttack.consumeClick()) {
               hit = true;
            }

            if (hit && bash >= 16 && Breath.can()) {
               Vec3 ahead = V.ahead(p.getYRot());
               if (f.owes > 0) {
                  mc.gameMode.releaseUsingItem(p);
                  Strikes.strike(p, f, 22);
               } else if (Core.guarded(p) && f.style.bash != null) {
                  bash = 0;
                  Breath.use(p, 14.0F);
                  if (p.onGround()) {
                     p.setDeltaMovement(p.getDeltaMovement().add(ahead.scale(0.5)));
                  }

                  Fighters.does(p, 124, ahead.x, ahead.z);
               }
            }
         }
      }
   }

   private static Vec3 wants(LocalPlayer p, Input in) {
      Vec3 ahead = V.ahead(p.getYRot());
      Vec3 left = new Vec3(ahead.z, 0.0, -ahead.x);
      Vec3 d = ahead.scale((in.up ? 1 : 0) - (in.down ? 1 : 0)).add(left.scale((in.left ? 1 : 0) - (in.right ? 1 : 0)));
      return d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize();
   }

   private static void dodge(LocalPlayer p, Input in) {
      Fighter f = Fighters.free(p);
      if (f.style.roll != null && Settings.allows(Settings.DODGE) && Breath.can()) {
         rolls = wants(p, in);
         if (rolls == Vec3.ZERO) {
            rolls = V.ahead(p.getYRot()).scale(-1.0);
         }

         roll = 0;
         slide = 99;
         Breath.use(p, 24.0F);
         Strikes.drop();
         if (p.isUsingItem()) {
            Minecraft.getInstance().gameMode.releaseUsingItem(p);
         }

         low(p, true);
         Fighters.does(p, 5, rolls.x, rolls.z);
      }
   }

   private static void rolls(LocalPlayer p, Input in) {
      in.forwardImpulse = in.leftImpulse = 0.0F;
      in.shiftKeyDown = in.jumping = false;
      double v = Tricks.roll(roll) * (p.onGround() ? 1.0 : 0.85);
      p.setDeltaMovement(rolls.x * v, p.getDeltaMovement().y, rolls.z * v);
      if (roll == 9) {
         low(p, false);
      }
   }

   private static void low(LocalPlayer p, boolean on) {
      if (on != posed) {
         posed = on;
         p.setForcedPose(on ? net.minecraft.world.entity.Pose.CROUCHING : null);
      }
   }

   private static void slides(LocalPlayer p, Input in) {
      in.forwardImpulse = in.leftImpulse = 0.0F;
      in.shiftKeyDown = false;
      if ((slide <= 1 || !p.horizontalCollision) && air <= 5 && !in.jumping) {
         double v = Tricks.slide(slide);
         p.setDeltaMovement(way.x * v, p.getDeltaMovement().y, way.z * v);
      } else {
         slide = 90;
         low(p, false);
         Fighter f = Fighters.of(p);
         if (f != null) {
            f.ends();
         }
      }
   }

   private static void hop(LocalPlayer p, Input in, Fighter f) {
      if (hops > 0 && f.style.hop != null && Settings.allows(Settings.HOP) && !(p.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ElytraItem)) {
         try {
            if (p.getAbilities().mayfly && TWICE.getInt(p) > 0) {
               return;
            }
         } catch (IllegalAccessException var8) {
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
   }

   static {
      Hints.whose = p -> Core.armed(p) || Skills.page(p) != null;
      Hints.moves = Moves::hints;
   }
}
