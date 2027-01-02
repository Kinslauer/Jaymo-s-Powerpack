package com.wope.darkscythe.core;

import net.minecraft.world.entity.LivingEntity;

/** How much of the Suit of Death one wears. */
public final class SetArmor {
   private SetArmor() {
   }

   public static int worn(LivingEntity e) {
      return Core.HERO.worn(e);
   }

   public static boolean full(LivingEntity e) {
      return Core.HERO.full(e);
   }
}
