package com.wope.armorrebalance.core.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import com.wope.armorrebalance.hero.HeroArmor;
import net.minecraft.world.item.ItemStack;

/** What a piece of clothing looks like, when it has a shape of its own. */
public final class Dress {
   private Dress() {
   }

   public static boolean worn(LivingEntity e) {
      for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
         if (e.getItemBySlot(s).getItem() instanceof HeroArmor) {
            return true;
         }
      }

      return false;
   }

   public static Mesh of(ItemStack s) {
      return s.getItem() instanceof HeroArmor a ? Mesh.get(a.mesh) : null;
   }
}
