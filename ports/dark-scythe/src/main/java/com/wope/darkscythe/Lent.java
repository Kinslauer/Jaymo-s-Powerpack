package com.wope.darkscythe;

import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.world.DeathWorld;
import com.wope.darkscythe.world.Risen;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the scythe and the suit do, lent to somebody who has neither in hand nor on: the Reaper of Jaymo's Kingdoms takes these one
 * by one from what its keeper kills. Kingdoms sets {@link #has} and {@link Foes#spares} and calls the rest by name
 * ({@code ScytheCompat}), so neither mod needs the other. What a use costs and how long it waits is Kingdoms' business.
 */
public final class Lent {
   public static final String RUSH = "rush", THROW = "throw", MARK = "mark", SHADE = "shade", HANDS = "hands", RISEN = "risen", GIANT = "giant",
      HOUR = "hour", PEACE = "peace", TERROR = "terror";
   /** What can be used. The others are there all the time. */
   public static final List<String> USES = List.of(RUSH, THROW, SHADE, HANDS, RISEN, GIANT, HOUR);
   /** The rush's cut. The scythe's own goes by what its holder's blows do. */
   private static final double RUSH_CUT = 8.0;
   /** How far off the hands and the risen come up. */
   private static final double PLACE = 14.0;
   /** Whether somebody has been lent something. Asked on both sides. */
   public static volatile BiPredicate<LivingEntity, String> has = (e, gift) -> false;

   private Lent() {
   }

   static boolean to(Entity e, String gift) {
      return e instanceof Player p && has.test(p, gift);
   }

   /** Does {@code gift} for {@code p}. False: it couldn't be done here and now. */
   public static boolean use(ServerPlayer p, String gift) {
      if (!p.isAlive() || p.isSpectator()) {
         return false;
      }
      return switch (gift) {
         case RUSH -> rush(p);
         case THROW -> Throw.throwsIt(cast(p, 0, false));
         case SHADE -> Shade.goes(cast(p, 1, false));
         case HANDS -> Deeds.hands(cast(p, 2, false));
         case RISEN -> risen(p);
         case GIANT -> DeathWorld.giant(p) == null && Deeds.calls.giant(cast(p, 3, false));
         case HOUR -> Deeds.calls.hour(cast(p, 3, true));
         default -> false;
      };
   }

   private static Cast cast(ServerPlayer p, int slot, boolean second) {
      return Cast.by(p, Core.HERO.skill(slot), second);
   }

   private static boolean rush(ServerPlayer p) {
      Vec3 look = p.getLookAngle().multiply(1.0, 0.0, 1.0);
      if (p.isPassenger() || look.lengthSqr() < 1.0E-6) {
         return false;
      }
      AABB box = p.getBoundingBox();
      Vec3 from = p.position();
      Vec3 by = DarkScythe.way(p.level(), p, look.normalize());
      if (by.lengthSqr() < 1.0E-6) {
         return false;
      }
      DarkScythe.goes(p, from, by);
      p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.5F);
      p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 0.8F, 0.7F);
      for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, box.expandTowards(by).inflate(0.45), e -> Foes.is(p, e))) {
         if (Hits.hurt(p, e, RUSH_CUT)) {
            Fx.slash(p.level(), Souls.BLOOD, Hits.middle(e), by.normalize(), 1.2 + e.getBbWidth(), 8.0, 220.0);
         }
      }
      return true;
   }

   private static boolean risen(ServerPlayer p) {
      Vec3 at = aims(p);
      Risen.raise(p, at);
      p.level().playSound(null, at.x, at.y, at.z, SoundEvents.SKELETON_AMBIENT, SoundSource.PLAYERS, 1.4F, 0.5F);
      p.level().playSound(null, at.x, at.y, at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 2.0F, 0.5F);
      Fx.smoke(p.level(), Souls.SMOKE, at.add(0.0, 0.2, 0.0), 2.4, 12, 24);
      return true;
   }

   /** Where the hands and the risen would come up now. */
   public static Vec3 aims(ServerPlayer p) {
      return Cast.spot(p, p.getLookAngle(), PLACE);
   }

   /** Whether {@code p}'s giant stands. */
   public static boolean giant(Player p) {
      return DeathWorld.giant(p) != null;
   }

   /** What a taken life looks like: the mark comes down on {@code x}. */
   public static void taken(LivingEntity x) {
      Reaping.comesDown(x);
   }

   /** Whether the skull burns over {@code e} for {@code p}, who has been lent the mark. A third of its life or less; never over players or bosses. */
   public static boolean marked(Player p, LivingEntity e) {
      return Foes.may(p, e) && e.getHealth() > 0.0F && e.getHealth() <= e.getMaxHealth() * Reaping.BAR && Reaping.takeable(e);
   }
}
