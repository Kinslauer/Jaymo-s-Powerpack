package com.wope.armorrebalance.core;

import com.wope.armorrebalance.hero.Hero;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class Core {
   /** Everything of this mod is under one name, what Armor Rebalance lent it too. */
   public static final String ID = "darkscythe";

   private Core() {
   }

   public static Identifier rl(String path) {
      return Identifier.fromNamespaceAndPath(ID, path);
   }

   public static boolean armed(LivingEntity e) {
      return Arms.of(e.getMainHandItem()) != null;
   }

   /** No shield is carried our way: the scythe takes both hands. */
   public static boolean guarded(LivingEntity e) {
      return false;
   }

   /** The moves without a weapon (the blows with the fists and the kick, the somersault, the slide): see {@link Settings#EVERYONE}. */
   public static boolean bare(LivingEntity e) {
      return e instanceof Player p && !armed(e) && (Settings.EVERYONE.get() || Hero.wears(p));
   }

   public static boolean fists(LivingEntity e) {
      return e.getMainHandItem().isEmpty() && bare(e);
   }

   public static boolean agile(LivingEntity e) {
      return armed(e) || bare(e);
   }

   /** The scythe has nothing to hold up against a blow. */
   public static boolean guards(LivingEntity e) {
      return false;
   }

   public static int since(LivingEntity e) {
      return e.getTicksUsingItem();
   }
}
