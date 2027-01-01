package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.gear.Garment;
import com.wope.armorrebalance.gear.SuitItem;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class Dress {
   private static final Map<Item, Identifier> GIVEN = new ConcurrentHashMap<>();

   private Dress() {
   }

   public static void put(Item i, Identifier mesh) {
      GIVEN.put(i, mesh);
   }

   public static Identifier of(ItemStack s) {
      return s.getItem() instanceof SuitItem a ? a.meshOf(s) : GIVEN.get(s.getItem());
   }

   public static Identifier picture(ItemStack s, String layer) {
      Identifier m = of(s);
      return m == null
         ? null
         : m.withPath(
            "textures/" + (s.getItem() instanceof Garment g && g.hasCustomColor(s) ? (layer == null ? "dye/" : "plain/") : "entity/") + m.getPath() + ".png"
         );
   }
}
