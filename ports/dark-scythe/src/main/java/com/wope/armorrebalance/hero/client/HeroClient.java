package com.wope.armorrebalance.hero.client;

import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.client.BehindStyle;
import com.wope.armorrebalance.core.client.Fighters;
import com.wope.armorrebalance.core.client.Styles;
import com.wope.armorrebalance.core.client.Things;
import com.wope.armorrebalance.core.skill.client.SkillClient;
import com.wope.armorrebalance.gear.Shape;
import com.wope.armorrebalance.hero.Hero;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

public final class HeroClient {
   private static final Map<Hero, Supplier<SkillClient.Bodies>> BODIES = new IdentityHashMap<>();
   private static SkillClient.Bodies plain;

   private HeroClient() {
   }

   public static synchronized SkillClient.Bodies plain() {
      if (plain != null) {
         return plain;
      } else {
         Fighters.wakes();
         plain = SkillClient.bodies;
         SkillClient.bodies = new SkillClient.Bodies() {
            private SkillClient.Bodies of(Player p) {
               Hero h = Hero.of(p.getMainHandItem());
               Supplier<SkillClient.Bodies> b = h == null ? null : HeroClient.BODIES.get(h);
               return b != null && b.get() != null ? b.get() : HeroClient.plain;
            }

            @Override
            public void acts(Player p, int act) {
               this.of(p).acts(p, act);
            }

            @Override
            public void gathers(Player p, int act) {
               this.of(p).gathers(p, act);
            }
         };
         return plain;
      }
   }

   public static void ready(Hero h, Style style, Map<Item, Style> styles, Look look, Map<Item, HeroClient.Own> looks, Supplier<SkillClient.Bodies> bodies) {
      plain();
      BODIES.put(h, bodies);

      for (DeferredHolder<Item, ? extends Item> w : h.weapons()) {
         Item i = (Item)w.get();
         Style s = styles.getOrDefault(i, style);
         HeroClient.Own o = looks.get(i);
         Look l = o == null ? look : o.look;
         Arms.Arm a = h.arm(w);
         s.ready(a.alone());
         Styles.put(a, () -> s, a.guarded() == a.alone() ? () -> s : () -> new BehindStyle(s));
         Things.shape(i, s.shapes(new Shape(h.rl(o == null ? "weapon" : o.mesh)), l));
         Things.look(i, l);
      }

      if (h.shield() != null) {
         style.shields(h.shield().shape());
      }
   }

   public static int worn(Hero h) {
      Player p = Minecraft.getInstance().player;
      return p == null ? 0 : h.worn(p);
   }

   public record Own(String mesh, Look look) {
   }
}
