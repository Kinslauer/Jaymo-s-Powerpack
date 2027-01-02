package com.wope.armorrebalance.combat;

import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Blow;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.Moveset;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.mixin.LivingEntityAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The blows, on the server's side: when one may begin, whom it meets and how hard. */
public final class Fights {
   private static final int HOP_REST = 6;
   private static final Map<Player, Fights.State> ALL = new WeakHashMap<>();
   /** Asked when a blow begins: the scythe wants to know. */
   public static final List<Consumer<ServerPlayer>> SWINGS = new CopyOnWriteArrayList<>();
   private static Fights.State falling;

   private Fights() {
   }

   public static Fights.State of(Player p) {
      return ALL.computeIfAbsent(p, k -> new Fights.State());
   }

   public static void again(Player original) {
      ALL.remove(original);
   }

   public static void tick(ServerPlayer p) {
      Fights.State s = ALL.get(p);
      if (s != null && s.charge >= 0 && !Core.armed(p)) {
         s.charge = -1;
      }
   }

   static void does(ServerPlayer p, int kind, float x, float z) {
      if (Float.isFinite(x) && Float.isFinite(z)) {
         Fights.State s = of(p);
         int now = p.tickCount;
         switch (kind) {
            case Net.HOP:
               if (!Core.agile(p) || !Settings.allows(Settings.HOP) || now - s.hopped < HOP_REST) {
                  return;
               }
               s.hopped = now;
               p.resetFallDistance();
               break;
            case Net.SLIDE:
               if (!Core.agile(p) || !Settings.allows(Settings.SLIDE)) {
                  return;
               }
               break;
            case Net.GATHER:
               if (!Core.armed(p)) {
                  return;
               }
               s.charge = now;
               break;
            case Net.LETS_GO:
               s.charge = -1;
               break;
            default:
               if (kind < Net.BLOW || !begins(p, s, kind - Net.BLOW)) {
                  return;
               }
               kind = Net.BLOW + s.code;
         }
         Net.others(p, kind, x, z);
      }
   }

   private static boolean begins(ServerPlayer p, Fights.State s, int code) {
      Moveset m = Arms.moves(p);
      int now = p.tickCount;
      if (m == null || now < s.next - 4.0) {
         return false;
      }
      if (code == Moveset.RIPOSTE || code == Moveset.HEAVY && s.charge < 0 || code == Moveset.PLUNGE && p.onGround() && p.fallDistance <= 0.0) {
         code = 0;
      }
      Blow b = m.of(code);
      if (b == null) {
         return false;
      }
      s.gathered = code == Moveset.HEAVY ? Mth.clamp((now - s.charge + 1) / (float)Moveset.GATHER, 0.0F, 1.0F) : 0.0F;
      s.charge = -1;
      s.code = code;
      s.began = now;
      s.open = true;
      s.next = Math.max((double)now, s.next) + b.rest() / Arms.rate(p);
      p.resetLastActionTime();
      for (Consumer<ServerPlayer> c : SWINGS) {
         c.accept(p);
      }
      return true;
   }

   static void meets(ServerPlayer p, int code, int[] ids) {
      Fights.State s = of(p);
      Moveset m = Arms.moves(p);
      if (s.open && p.tickCount - s.began <= 40 && m != null && (code == s.code || s.code == 0)) {
         s.open = false;
         Blow b = m.of(s.code);
         if (b != null) {
            float power = b.power()
               * (s.code == Moveset.HEAVY ? Mth.lerp(s.gathered, 1.0F, Moveset.GATHERED)
                  : (s.code == Moveset.PLUNGE ? 1.0F + (float)Math.min(p.fallDistance, 6.0) * 0.07F : 1.0F))
               * Settings.power();
            double reach = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + b.far() + (p.isCreative() ? 3 : 0) + 1.6;
            List<Integer> done = new ArrayList<>();
            for (int id : ids) {
               if (done.size() < 10 && !done.contains(id)) {
                  done.add(id);
                  Entity e = p.level().getEntity(id);
                  if (e != null && e != p && e.isAlive() && e.isAttackable() && !(away(p, e) > reach) && sees(p, e)
                     && (done.size() <= 1 || e instanceof LivingEntity l && Foes.swept(p, l))) {
                     strike(p, s, e, b, power * (done.size() == 1 ? 1.0F : 0.7F), m.strong(s.code));
                  }
               }
            }
            if (s.code == Moveset.PLUNGE) {
               p.fallDistance *= 0.3;
            }
         }
      }
   }

   static double away(Player p, Entity e) {
      Vec3 eye = p.getEyePosition();
      AABB b = e.getBoundingBox();
      return new Vec3(Mth.clamp(eye.x, b.minX, b.maxX), Mth.clamp(eye.y, b.minY, b.maxY), Mth.clamp(eye.z, b.minZ, b.maxZ)).distanceTo(eye);
   }

   public static boolean sees(Player p, Entity e) {
      Vec3 eye = p.getEyePosition();
      for (double h : new double[]{0.5, 0.9, 0.15}) {
         if (p.level().clip(new ClipContext(eye, new Vec3(e.getX(), e.getY(h), e.getZ()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType()
            == HitResult.Type.MISS) {
            return true;
         }
      }
      return false;
   }

   private static void strike(ServerPlayer p, Fights.State s, Entity e, Blow b, float power, boolean strong) {
      boolean runs = p.isSprinting();
      s.now = b;
      s.power = power;
      s.strong = strong;
      falling = s;
      s.by = p;
      try {
         // the game would weaken a blow that follows the last one too soon: ours have waits of their own
         ((LivingEntityAccess)p).darkscythe$strength(1000);
         if (runs) {
            p.setSprinting(false);
         }
         if (e instanceof LivingEntity l) {
            l.damageCooldownTime = 0;
         }
         p.attack(e);
         if (strong && e instanceof LivingEntity) {
            p.crit(e);
         }
      } finally {
         falling = null;
         s.now = null;
         s.by = null;
         if (runs) {
            p.setSprinting(true);
         }
      }
   }

   /** One of our blows is being dealt right now by this one: the game's own criticals and sweeps stay out of it. */
   public static boolean strikes(Entity by) {
      return falling != null && falling.by == by;
   }

   public static double shoved(double strength) {
      return falling != null && falling.now != null ? strength * falling.now.shove() : strength;
   }

   private static void sound(Entity at, SoundEvent s, float volume, float pitch) {
      at.level().playSound(null, at.getX(), at.getY(), at.getZ(), s, SoundSource.PLAYERS, volume, pitch * (0.95F + at.level().getRandom().nextFloat() * 0.1F));
   }

   /** What a blow does before armour. */
   public static float hurt(LivingEntity t, DamageSource src, float amount) {
      if (falling == null || falling.now == null || src.getEntity() != falling.by) {
         return amount;
      }
      Fights.State s = falling;
      float a = amount * s.power;
      boolean reels = Stagger.is(t);
      if (reels) {
         a *= Stagger.DEEPER;
      }
      if (!reels && Stagger.shake(t, s.now.impact() * (s.code == Moveset.HEAVY ? Mth.lerp(s.gathered, 0.8F, 1.5F) : 1.0F))) {
         sound(t, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.6F);
      }
      Vec3 d = t.position().subtract(s.by.position());
      Net.others(t, Net.REEL, d.x, d.z);
      return a;
   }

   public static void done(LivingEntity target, DamageSource source, float amount) {
      if (source.getEntity() instanceof ServerPlayer p && target != p && amount > 0.0F && strikes(p)) {
         Net.struck(p, target, amount, falling.strong || Stagger.is(target) ? 1 : 0);
      }
   }

   public static final class State {
      int code = -1;
      int began = -999;
      int charge = -1;
      int hopped = -999;
      double next;
      float gathered;
      boolean open;
      Player by;
      Blow now;
      float power;
      boolean strong;
   }
}
