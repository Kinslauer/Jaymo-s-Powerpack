package com.wope.armorrebalance.hero.client;

import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.client.Styles;
import com.wope.armorrebalance.core.client.Things;
import com.wope.armorrebalance.gear.Shape;
import com.wope.armorrebalance.hero.Hero;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

public final class HeroClient {
   private HeroClient() {
   }

   public static void ready(Hero h, Item weapon, Style style, Look look) {
      Arms.Arm a = Arms.of(weapon);
      style.ready(a.alone());
      Styles.put(a, style);
      Things.shape(weapon, style.shapes(new Shape(h.rl("weapon")), look));
      Things.look(weapon, look);
   }

   public static int worn(Hero h) {
      Player p = Minecraft.getInstance().player;
      return p == null ? 0 : h.worn(p);
   }
}
