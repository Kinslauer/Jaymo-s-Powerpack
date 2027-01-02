package com.wope.armorrebalance.core;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

public final class Foes {
   /** Others on one's side that the game doesn't know of (Jaymo's Kingdoms sets this: its thralls, its workers). */
   public static volatile BiPredicate<Player, LivingEntity> spares = (p, e) -> false;

   private Foes() {
   }

   public static boolean is(Player p, LivingEntity e) {
      if (!may(p, e)) {
         return false;
      } else {
         return e instanceof Player q ? p.canHarmPlayer(q) && !q.isCreative() : e instanceof Enemy || e instanceof Mob m && m.getTarget() == p;
      }
   }

   public static boolean swept(Player p, LivingEntity e) {
      if (!may(p, e) || e instanceof ArmorStand) {
         return false;
      } else if (e instanceof Player q) {
         return p.canHarmPlayer(q) && !q.isCreative();
      } else {
         return e instanceof Mob mx && mx.getTarget() == p
            ? true
            : !(e instanceof AbstractVillager)
               && !(e instanceof IronGolem)
               && !(e instanceof SnowGolem)
               && !(e instanceof AbstractHorse h && h.isTamed())
               && !(e instanceof Mob m && m.isLeashed());
      }
   }

   public static boolean may(Player p, LivingEntity e) {
      return e != p
         && e.isAlive()
         && !e.isSpectator()
         && !p.isAlliedTo(e)
         && !(e instanceof OwnableEntity t && t.getOwnerReference() != null && p.getUUID().equals(t.getOwnerReference().getUUID()))
         && !spares.test(p, e);
   }

   public static List<LivingEntity> around(Player p, double r) {
      return p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r), e -> e.distanceTo(p) <= r + e.getBbWidth() / 2.0F && is(p, e));
   }
}
