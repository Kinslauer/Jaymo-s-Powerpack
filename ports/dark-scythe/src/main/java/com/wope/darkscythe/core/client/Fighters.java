package com.wope.darkscythe.core.client;

import com.wope.armorrebalance.core.client.BehindStyle;
import com.wope.armorrebalance.core.client.Fighter;
import com.wope.armorrebalance.hero.client.Style;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

public final class Fighters {
   public static Style style;
   static final Map<Item, Style> MORE = new HashMap<>();

   private Fighters() {
   }

   public static void more(Item i, Style s) {
      MORE.put(i, s);
   }

   public static Fighter of(LivingEntity e) {
      Fighter f = com.wope.armorrebalance.core.client.Fighters.of(e);
      if (f == null) {
         return null;
      } else {
         com.wope.armorrebalance.core.client.Style s = f.style() instanceof BehindStyle b ? b.own : f.style();
         return s != style && (style == null || s.getClass() != style.getClass()) && !MORE.containsValue(s) ? null : f;
      }
   }
}
