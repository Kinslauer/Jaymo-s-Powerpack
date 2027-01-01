package com.wope.darkscythe.core.client;

import com.wope.armorrebalance.core.client.Things;
import com.wope.armorrebalance.hero.client.HeroClient;
import com.wope.armorrebalance.hero.client.Look;
import com.wope.armorrebalance.hero.client.HeroClient.Own;
import com.wope.darkscythe.core.Core;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class Models {
   public static final IClientItemExtensions EXTENSIONS = com.wope.armorrebalance.core.client.Models.EXTENSIONS;
   public static Look look = new Look(8.0F, -3.0F, 8.0F);
   static final Map<Item, Own> MORE = new HashMap<>();

   private Models() {
   }

   public static void more(Item i, String mesh, Look l) {
      MORE.put(i, new Own(mesh, l));
   }

   public static LivingEntity holder(ItemStack s) {
      return Things.holder(s);
   }

   public static int worn() {
      return HeroClient.worn(Core.HERO);
   }
}
