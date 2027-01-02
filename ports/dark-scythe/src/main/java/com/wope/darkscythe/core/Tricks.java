package com.wope.darkscythe.core;

import com.wope.armorrebalance.combat.Net;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class Tricks {
   public static final int POWER = 2;
   public static final int GUARD = 3;

   private Tricks() {
   }

   public static void power(Player p, int kind) {
      if (p instanceof ServerPlayer s && s.connection != null) {
         Net.all(s, kind, 0.0, 0.0);
      }
   }
}
