package com.wope.darkscythe;

import com.wope.darkscythe.mixin.MobAccess;
import net.minecraft.world.entity.LivingEntity;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Stun;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.core.SetArmor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.phys.Vec3;

public final class Peace {
   static final TagKey<EntityType<?>> FEARLESS = TagKey.create(Registries.ENTITY_TYPE, Core.rl("fears_no_death"));
   static final int GRUDGE = 600;
   static final int CALLS = 10;
   static final double PACK = 12.0;
   static final double WATCH = 40.0;
   static final double ASIDE = 2.6;
   private static final Map<Mob, Map<UUID, Long>> ANGRY = new WeakHashMap<>();

   private Peace() {
   }

   /** One the monsters keep the peace with. */
   private static boolean keeps(Player p) {
      return SetArmor.full(p) || Lent.to(p, Lent.PEACE);
   }

   private static boolean fearless(Mob m) {
      return Stun.boss(m) || m.typeHolder().is(FEARLESS);
   }

   private static boolean monster(Mob m) {
      return m instanceof Enemy || m.getType().getCategory() == MobCategory.MONSTER;
   }

   public static boolean angry(Mob m, Player p) {
      Map<UUID, Long> g = ANGRY.get(m);
      return g != null && g.getOrDefault(p.getUUID(), 0L) > m.level().getGameTime()
         ? true
         : m instanceof TraceableEntity t && t.getOwner() instanceof Mob o && o != m && !(o instanceof TraceableEntity) && angry(o, p);
   }

   public static boolean spares(Entity looks, Player p) {
      return looks instanceof Mob m && !p.level().isClientSide() && !fearless(m)
         ? Shade.is(p) || monster(m) && Rules.peace() && keeps(p) && !angry(m, p)
         : false;
   }
   /** Whether a mob may go for this one at all. */
   public static boolean may(Mob m, LivingEntity target) {
      return !(target instanceof ServerPlayer p) || !spares(m, p);
   }

   /** A mob wants this one. False: it leaves it alone. */
   public static boolean targets(Mob m, LivingEntity target) {
      if (!(target instanceof ServerPlayer p) || !spares(m, p)) {
         return true;
      }

      if (((MobAccess)m).darkscythe$wants().getAvailableGoals().stream().anyMatch(WrappedGoal::isRunning)) {
         Later.in(p.level(), 1, () -> rests(m));
      }

      return false;
   }

   private static void rests(Mob m) {
      if (m.getTarget() == null) {
         ((MobAccess)m).darkscythe$wants().getAvailableGoals().stream().filter(WrappedGoal::isRunning).toList().forEach(WrappedGoal::stop);
      }
   }
   /** False: one that keeps the peace doesn't hurt by touch either. */
   public static boolean touches(LivingEntity x, DamageSource s) {
      if (x instanceof ServerPlayer p && s.getEntity() instanceof Mob m) {
         if (s.getDirectEntity() == m && !s.is(DamageTypeTags.IS_EXPLOSION) && spares(m, p)) {
            return false;
         }

         if (angry(m, p)) {
            grudge(m, p);
         }
      }

      return true;
   }

   public static void struck(LivingEntity x, DamageSource s) {
      if (x instanceof Mob m && s.getEntity() instanceof ServerPlayer p && !Shade.is(p) && keeps(p)) {
         wakes(m, p);
      }
   }

   private static void grudge(Mob m, Player p) {
      ANGRY.computeIfAbsent(m, x -> new HashMap<>(2)).put(p.getUUID(), m.level().getGameTime() + 600L);
   }

   private static void wakes(Mob m, ServerPlayer p) {
      boolean was = angry(m, p);
      grudge(m, p);
      if (!was) {
         Later.in(
            p.level(),
            10,
            () -> {
               if (m.isAlive() && p.isAlive() && angry(m, p)) {
                  for (Mob o : m.level()
                     .getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(12.0), ox -> ox != m && kin(m, ox) && !angry(ox, p) && (ox.hasLineOfSight(m) || ox.hasLineOfSight(p)))) {
                     grudge(o, p);
                     follows(o, p);
                  }
               }
            }
         );
      }
   }

   private static boolean kin(Mob a, Mob b) {
      return a.getType() == b.getType() || a instanceof AbstractPiglin && b instanceof AbstractPiglin || a instanceof Raider && b instanceof Raider;
   }

   private static void follows(Mob o, ServerPlayer p) {
      if (o instanceof AbstractPiglin) {
         o.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, p.getUUID(), 600L);
      } else {
         if (o instanceof HoglinBase && o.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
            return;
         }

         if (o instanceof HoglinBase) {
            o.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_TARGET, p, 200L);
         } else if (o.getTarget() == null) {
            o.setTarget(p);
         }
      }
   }

   static void forgets(ServerPlayer p) {
      for (Map<UUID, Long> g : ANGRY.values()) {
         g.remove(p.getUUID());
      }

      for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(40.0), mx -> !fearless(mx))) {
         drops(m, p);
      }
   }

   private static void drops(Mob m, Player p) {
      Brain<?> b = m.getBrain();
      if (b.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) && b.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == p) {
         b.eraseMemory(MemoryModuleType.ATTACK_TARGET);
      }

      if (b.hasMemoryValue(MemoryModuleType.ANGRY_AT) && p.getUUID().equals(b.getMemory(MemoryModuleType.ANGRY_AT).orElse(null))) {
         b.eraseMemory(MemoryModuleType.ANGRY_AT);
      }

      if (m instanceof NeutralMob n && n.getPersistentAngerTarget() != null && p.getUUID().equals(n.getPersistentAngerTarget().getUUID())) {
         n.stopBeingAngry();
      }

      if (m.getLastHurtByMob() == p) {
         m.setLastHurtByMob(null);
      }

      if (m.getTarget() == p) {
         m.setTarget(null);
         rests(m);
         m.getNavigation().stop();
         if (m instanceof Creeper c) {
            c.setSwellDir(-1);
         }
      }
   }
   public static void tick(ServerPlayer p) {
      if (!p.isSpectator() && p.tickCount % 5 == 0 && Rules.peace() && keeps(p)) {
         if (p.tickCount % 10 == 0) {
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(40.0), mx -> mx.getTarget() == p && spares(mx, p))) {
               drops(m, p);
            }
         }

         aside(p);
      }
   }

   private static boolean hers(Mob m, Player p) {
      return m instanceof OwnableEntity o && o.getOwnerReference() != null && p.getUUID().equals(o.getOwnerReference().getUUID());
   }

   private static void aside(ServerPlayer p) {
      Entity rides = (Entity)(p.getVehicle() == null ? p : p.getVehicle());
      double wide = rides == p ? 0.0 : 2.0;
      List<PathfinderMob> near = p.level()
         .getEntitiesOfClass(
            PathfinderMob.class,
            rides.getBoundingBox().inflate(2.6 + wide, 1.0, 2.6 + wide),
            mx -> mx.getTarget() == null && mx.onGround() && !mx.isPassenger() && !hers(mx, p) && spares(mx, p) && !Stun.is(mx)
         );
      if (!near.isEmpty()) {
         Vec3 way = Vec3.directionFromRotation(0.0F, p.getYRot());
         Vec3 side = new Vec3(-way.z, 0.0, way.x);

         for (PathfinderMob m : near) {
            Vec3 d = m.position().subtract(rides.position()).multiply(1.0, 0.0, 1.0);
            double s = d.dot(side);
            double f = d.dot(way);
            if (!(f < -0.6)) {
               Vec3 to = m.position().add(side.scale((s >= 0.0 ? 1 : -1) * (2.2 + wide))).add(way.scale(0.4));
               m.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
               m.getLookControl().setLookAt(p, 40.0F, 40.0F);
            }
         }
      }
   }
}
