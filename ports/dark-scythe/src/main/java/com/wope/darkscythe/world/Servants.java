package com.wope.darkscythe.world;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;

/** What others do about the dead one has called. */
public final class Servants {
   private Servants() {
   }

   /** False: this mob has no business with a servant. */
   public static boolean targets(Mob m, LivingEntity target) {
      return !(target instanceof Servant s) || s.level().isClientSide() || Servant.may(m, s);
   }

   /** False: the giant takes the hit for the one it carries. */
   public static boolean struck(LivingEntity x, DamageSource s, float amount) {
      if (x instanceof ServerPlayer p
         && p.getVehicle() instanceof Giant g
         && g.of(p)
         && !s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
         && !s.is(DamageTypeTags.BYPASSES_EFFECTS)
         && !s.is(DamageTypes.MAGIC)
         && !s.is(DamageTypes.INDIRECT_MAGIC)
         && !s.is(DamageTypes.WITHER)) {
         if (s.getEntity() != null && s.getEntity() != p) {
            g.hurtServer(p.level(), s, amount);
         }

         return false;
      }

      return true;
   }

   /** While the giant rises, its rider stays in its hand. */
   public static boolean holds(Player p) {
      return p.getVehicle() instanceof Giant g && g.isAlive() && !g.isRemoved() && g.does("rise");
   }

   public static void leaves(ServerPlayer p) {
      if (p.getVehicle() instanceof Giant g) {
         p.stopRiding();
         p.setPos(g.getX(), g.getY(), g.getZ());
         g.discard();
      }

      for (Servant s : p.level().getEntities(EntityTypeTest.forClass(Servant.class), x -> x.of(p))) {
         s.discard();
      }
   }
}
