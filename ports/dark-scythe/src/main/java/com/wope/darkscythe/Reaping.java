package com.wope.darkscythe;

import com.wope.armorrebalance.combat.Fights;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.registries.Registries;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.core.skill.Stun;
import com.wope.darkscythe.core.Core;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

public final class Reaping {
   static final double REACH = 3.6;
   static final double EDGE = 0.4;
   static final double WIDE = 80.0;
   static final float BAR = 0.33333334F;
   static final float PER_SOUL = 0.033333335F;
   static final float STRONG = 1.5F;
   private static final float HOLDS = 0.35F;
   private static boolean wide;
   private static boolean still;
   private static LivingEntity taken;
   private static final Map<ServerPlayer, Long> STRUCK = new WeakHashMap<>();

   private Reaping() {
   }

   static LivingEntity reaper(DamageSource s, LivingEntity target) {
      return s.getEntity() instanceof LivingEntity by && s.getDirectEntity() == by && by != target && DarkScythe.held(by) ? by : null;
   }

   static boolean byHand() {
      return wide || !Skills.quiet();
   }

   static boolean first() {
      return !Skills.quiet();
   }

   public static float bar(Player p) {
      return 0.33333334F + 0.033333335F * Souls.of(p);
   }

   public static boolean weak(Player p, LivingEntity e) {
      return e.getHealth() <= e.getMaxHealth() * bar(p) && e.getHealth() > 0.0F && Foes.is(p, e);
   }

   /** What a life being taken looks and sounds like. */
   static void comesDown(LivingEntity x) {
      if (x.level() instanceof ServerLevel l) {
         Vec3 at = Hits.middle(x);
         Fx.own(l, Core.own(6), Souls.BLOOD, null, x.getBbWidth(), x.getBbHeight(), 13, at, Vec3.ZERO);
         l.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8F, 0.55F);
         l.playSound(null, at.x, at.y, at.z, SoundEvents.WITHER_SKELETON_HURT, SoundSource.PLAYERS, 0.5F, 0.6F);
      }
   }

   static boolean takeable(LivingEntity e) {
      return mortal(e) && !(e instanceof ArmorStand);
   }

   static boolean mortal(LivingEntity e) {
      return !(e instanceof Player) && !Stun.boss(e);
   }
   public static float touch(LivingEntity x, DamageSource source, float amount) {
      if (reaper(source, x) instanceof ServerPlayer p && (x == taken || weak(p, x))) {
         if (!mortal(x)) {
            return amount * STRONG;
         }

         comesDown(x);
         return Math.max(amount, x.getHealth() + x.getAbsorptionAmount());
      }

      return amount;
   }

   static void takes(ServerPlayer p, LivingEntity e) {
      taken = e;

      try {
         stands(p, e, 1.0);
      } finally {
         taken = null;
      }
   }

   static boolean stands(ServerPlayer p, LivingEntity e, double much) {
      boolean was = still;
      still = true;

      boolean var5;
      try {
         var5 = Hits.hurt(p, e, much);
      } finally {
         still = was;
      }

      return var5;
   }
   /** How hard one is shoved: not at all while the dead hold it, and less by a sweep. */
   public static double thrown(LivingEntity e, double strength) {
      if (still) {
         return 0.0;
      }

      return strength <= 0.401 && !Fights.strikes(e.getLastHurtByMob()) && e.getLastHurtByMob() instanceof ServerPlayer p && DarkScythe.held(p) && just(p)
         ? strength * HOLDS
         : strength;
   }

   private static boolean just(ServerPlayer p) {
      Long t = STRUCK.get(p);
      return t != null && Math.abs(p.level().getGameTime() - t) < 4L;
   }

   static void struck(ServerPlayer p) {
      STRUCK.put(p, p.level().getGameTime());
   }

   /** One strikes at somebody. False: the blow doesn't happen. */
   public static boolean strikes(ServerPlayer p, Entity at) {
      if (!DarkScythe.held(p) && Shade.is(p)) {
         Shade.strikes(p);
         return false;
      }

      if (DarkScythe.held(p)) {
         if (Throw.away(p)) {
            return false;
         }

         if (Shade.is(p)) {
            Shade.strikes(p);
            return false;
         }

         // our own blows sweep by themselves; this is for the game's
         if (!Fights.strikes(p) && !just(p) && !(p.getAttackStrengthScale(0.5F) < 0.9F)) {
            struck(p);
            wide(p);
            blow(p, null, ahead(p, at instanceof LivingEntity x ? x : null));
         }
      }

      return true;
   }

   /** One of our blows begins. */
   static void swings(ServerPlayer p) {
      if (DarkScythe.held(p) && !Throw.away(p)) {
         if (Shade.is(p)) {
            Shade.strikes(p);
         } else if (!p.isSpectator()) {
            struck(p);
         }
      }
   }

   private static void wide(ServerPlayer p) {
      Fx.own(p.level(), Core.own(7), Souls.BLOOD, p, reach(p) - 0.2, 0.0, 1, p.position(), Vec3.ZERO);
   }

   private static double reach(ServerPlayer p) {
      return 3.6 + 0.4 * EnchantmentHelper.getItemEnchantmentLevel(
               p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SWEEPING_EDGE), p.getMainHandItem()
            );
   }

   static List<LivingEntity> ahead(ServerPlayer p, LivingEntity but) {
      double r = reach(p);
      double least = Math.cos(Math.toRadians(80.0));
      Vec3 way = Vec3.directionFromRotation(0.0F, p.getYRot());
      List<LivingEntity> l = new ArrayList<>();

      for (LivingEntity e : Hits.foes(p, p.position().add(0.0, 1.0, 0.0), r + 1.0)) {
         Vec3 d = e.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
         double far = d.length() - e.getBbWidth() / 2.0F;
         if (e != but && far <= r && (far < 0.6 || d.normalize().dot(way) >= least) && p.hasLineOfSight(e)) {
            l.add(e);
         }
      }

      return l;
   }

   static void blow(ServerPlayer p, LivingEntity first, List<LivingEntity> others) {
      if (first != null || !others.isEmpty()) {
         float much = (float)p.getAttributeValue(Attributes.ATTACK_DAMAGE);
         Later.in(p.level(), 2, () -> {
            if (p.isAlive() && !p.isRemoved() && DarkScythe.held(p)) {
               if (first != null && cuts(p, first, much, true)) {
                  p.getMainHandItem().hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
               }

               for (LivingEntity e : others) {
                  cuts(p, e, much, false);
               }
            }
         });
      }
   }

   private static boolean cuts(ServerPlayer p, LivingEntity e, float much, boolean first) {
      if (e.isAlive() && e.level() == p.level()) {
         ServerLevel l = p.level();
         DamageSource by = p.damageSources().playerAttack(p);
         float all = EnchantmentHelper.modifyDamage(l, p.getMainHandItem(), e, by, much);
         int still = e.damageCooldownTime;
         e.damageCooldownTime = 0;
         boolean was = wide;
         wide = true;

         boolean hit;
         try {
            hit = first ? Hits.deal(e, by, all) : Skills.quietly(() -> Hits.deal(e, by, all));
         } finally {
            wide = was;
         }

         if (!hit) {
            e.damageCooldownTime = still;
         } else {
            EnchantmentHelper.doPostAttackEffects(l, e, by);
         }

         return hit;
      } else {
         return false;
      }
   }

}
