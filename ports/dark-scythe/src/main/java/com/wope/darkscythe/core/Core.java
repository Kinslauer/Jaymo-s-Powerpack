package com.wope.darkscythe.core;

import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Blow;
import com.wope.armorrebalance.core.Moveset;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.hero.Hero;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Core {
   public static final String ID = "darkscythe";
   public static final Hero HERO = new Hero(ID);
   private static final Moveset MOVES = new Moveset(
      new Blow[]{Blow.slash(0.9, 85.0, 12.0, 0.5, 11), Blow.slash(0.95, 45.0, 16.0, 0.6, 11), Blow.slash(1.5, 140.0, 26.0, 1.1, 15)},
      Blow.slash(1.3, 80.0, 19.0, 1.0, 12),
      Blow.slash(1.7, 40.0, 28.0, 1.0, 12),
      Blow.slash(2.0, 80.0, 14.0, 1.1, 13),
      Blow.slash(1.7, 150.0, 34.0, 1.4, 15),
      null
   );
   private static final Set<String> PICTURES = Set.of("dial", "dial_floor", "dusk", "graves", "hole");

   private Core() {
   }

   /** How the scythe fights. Its pace is a hand's four blows a second and the scythe's own -3.1 (an item can't be asked yet). */
   public static Arms.Arm arm() {
      return new Arms.Arm(Arms.Kind.OTHER, 0.9, MOVES, MOVES);
   }

   public static Identifier rl(String path) {
      return Identifier.fromNamespaceAndPath(ID, path);
   }

   public static int own(int n) {
      return HERO.own(n);
   }

   public static String named(String name) {
      return name.indexOf(':') >= 0 ? name : ID + ":" + name;
   }

   public static Identifier named(Identifier name) {
      return name;
   }

   public static String fx(String name) {
      return PICTURES.contains(name) ? ID + ":" + name : name;
   }

   public static void skills(int colour, Skill... skills) {
      HERO.skills(colour, skills);
   }

   public static double might(LivingEntity e) {
      return HERO.might(e);
   }

   public static boolean weapon(ItemStack s) {
      return HERO.weapon(s);
   }

   public static boolean armed(LivingEntity e) {
      return HERO.armed(e);
   }

   public static boolean armed(Player e) {
      return HERO.armed(e);
   }
}
