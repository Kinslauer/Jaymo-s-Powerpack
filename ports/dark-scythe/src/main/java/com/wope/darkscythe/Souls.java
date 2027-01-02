package com.wope.darkscythe;

import net.minecraft.world.damagesource.DamageSource;
import com.wope.armorrebalance.core.Kept;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Look;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.core.skill.Stun;
import com.wope.armorrebalance.hero.Count;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.core.SetArmor;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class Souls {
   public static final Look BLOOD = new Look(15217210, 16751238, 2755088, 3);
   public static final Look SOUL = new Look(9427184, 15006463, 2774120, 5);
   public static final Look BONE = new Look(14208432, 16774876, 2761760, 1);
   public static final Look SMOKE = new Look(3811894, 5913156, 1314326, 7);
   static final int CURSE = 240;
   static final float DRINKS = 0.25F;
   static final float DRAUGHT = 4.0F;
   static final float PER_SOUL = 1.5F;
   static final float LIFE_PER_SOUL = 2.0F;
   static final float TORN = 40.0F;
   static final int REST = 600;
   static final int SOONER = 20;
   private static final String AGAIN = "darkscythe_again";
   private static final Map<LivingEntity, Float> CUT = new WeakHashMap<>();

   private Souls() {
   }

   static Count count() {
      return SuitOfDeath.SOULS;
   }

   public static int of(LivingEntity e) {
      return count().of(e);
   }
   public static float strike(LivingEntity x, DamageSource source, float amount) {
      return Reaping.byHand() && Reaping.reaper(source, x) instanceof Player p && SetArmor.full(p) ? amount + of(p) * PER_SOUL : amount;
   }

   public static void damage(LivingEntity x, DamageSource source, float amount) {
      LivingEntity by = Reaping.reaper(source, x);
      if (by != null && !(amount <= 0.0F)) {
         x.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 240, 0), by);
         x.addEffect(new MobEffectInstance(MobEffects.WITHER, 240, 0), by);
         if (Reaping.first()) {
            by.heal(Math.min(4.0F, amount * 0.25F));
         }

         if (by instanceof ServerPlayer p && Stun.boss(x) && SetArmor.full(p)) {
            float cut;
            for (cut = CUT.getOrDefault(x, 0.0F) + Math.min(amount, x.getHealth()); cut >= 40.0F; cut -= 40.0F) {
               comes(p, x);
            }

            CUT.put(x, cut);
         }
      }
   }
   /** One dies. False: not yet, for the souls one carries. */
   public static boolean dies(LivingEntity x, DamageSource source) {
      if (x instanceof ServerPlayer p && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && SetArmor.full(p)) {
         int n = of(p);
         if (n != 0) {
            count().set(p, 0);
            circle(p);
            Kept.of(p).putLong("darkscythe_again", p.level().getGameTime() + 600L);
            p.setHealth(Math.min(p.getMaxHealth(), n * 2.0F));
            p.clearFire();
            p.damageCooldownTime = 40;
            ServerLevel l = p.level();
            l.sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 1.0, p.getZ(), 12 * n, 0.5, 0.8, 0.5, 0.08);
            l.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 1.0, p.getZ(), 40, 0.3, 0.6, 0.3, 0.12);
            l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8F, 0.6F);
            return false;
         }
      }

      return true;
   }
   public static void killed(LivingEntity dead, DamageSource source) {
      if (source.getEntity() instanceof ServerPlayer p && dead != p && !(dead instanceof ArmorStand) && SetArmor.full(p)) {
         comes(p, dead);
      }
   }

   static void comes(ServerPlayer p, LivingEntity from) {
      long now = p.level().getGameTime();
      long again = Kept.of(p).getLongOr("darkscythe_again", 0L);
      if (now >= again || again - now > 600L) {
         int n = of(p);
         if (n < count().most()) {
            count().set(p, n + 1);
         }

         Later.in(p.level(), 17, () -> circle(p));

         for (String s : Deeds.QUICK) {
            Skills.sooner(p, Core.named(s), 20);
         }

         Vec3 at = Hits.middle(from);
         ServerLevel l = p.level();
         Fx.own(l, Core.own(0), SOUL, p, 1.0, 0.0, 18, at, Vec3.ZERO);
         l.playSound(null, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.6F, 0.75F + 0.1F * n);
         int now5 = Math.min(count().most(), n + 1);
         Later.in(l, 16, () -> l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 0.5F + 0.12F * now5));
      }
   }
   public static void tick(ServerPlayer p) {
      if (!p.isRemoved()) {
         if (p.tickCount % 10 == 0 && of(p) > 0 && !SetArmor.full(p)) {
            count().set(p, 0);
            circle(p);
         }

         if (p.tickCount % 30 == 0 && of(p) > 0) {
            circle(p);
         }
      }
   }

   static void circle(ServerPlayer p) {
      Fx.own(p.level(), Core.own(1), SOUL, p, of(p), p.tickCount % 24000, 32, p.position(), Vec3.ZERO);
   }
}
