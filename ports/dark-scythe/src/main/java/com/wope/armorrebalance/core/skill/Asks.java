package com.wope.armorrebalance.core.skill;

import net.minecraft.world.entity.player.Player;

public final class Asks {
   private Asks() {
   }

   public static int why(Player p, Skill s, int left, int again, float charge) {
      return Skills.why(p, s, left, again, charge);
   }

   public static int wait(Player p, Skill s) {
      return Skills.wait(p, s);
   }

   public static int charges(Player p, Skill s, int left) {
      return Skills.charges(p, s, left);
   }

   public static int act(Skill s, int number, boolean second) {
      return second && s.second() >= 0 ? s.second() : number;
   }
}
