package com.wope.armorrebalance.core;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Which weapons move our way, and how. Only the ones that ask for it: the rest of the pack has a fight of its own. */
public final class Arms {
   public static final Arms.Arm FISTS = new Arms.Arm(Arms.Kind.OTHER, 4.0, Moveset.FISTS, null);
   private static final Map<Item, Arms.Arm> KNOWN = new ConcurrentHashMap<>();

   private Arms() {
   }

   public static void put(Item i, Arms.Arm a) {
      KNOWN.put(i, a);
   }

   public static Arms.Arm of(Item i) {
      return KNOWN.get(i);
   }

   public static Arms.Arm of(ItemStack s) {
      return s.isEmpty() ? null : KNOWN.get(s.getItem());
   }

   private static Arms.Arm fights(LivingEntity e) {
      return Core.fists(e) ? FISTS : of(e.getMainHandItem());
   }

   public static Moveset moves(LivingEntity e) {
      Arms.Arm a = fights(e);
      return a == null ? null : a.moves(Core.guarded(e));
   }

   public static float rate(LivingEntity e) {
      Arms.Arm a = fights(e);
      return a != null && e.getAttributes().hasAttribute(Attributes.ATTACK_SPEED)
         ? (float)Mth.clamp(e.getAttributeValue(Attributes.ATTACK_SPEED) / a.pace, 0.6, 1.7)
         : 1.0F;
   }

   public record Arm(Arms.Kind kind, double pace, Moveset alone, Moveset guarded) {
      public Moveset moves(boolean shield) {
         return shield ? this.guarded : this.alone;
      }
   }

   public enum Kind {
      SWORD,
      AXE,
      SPEAR,
      HAMMER,
      BOW,
      OTHER;
   }
}
