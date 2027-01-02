package com.wope.armorrebalance.core.client;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

public final class Glows {
   private static final Map<Identifier, RenderType> LIGHT = new ConcurrentHashMap<>();
   private static final Set<RenderType> ADDS = ConcurrentHashMap.newKeySet();

   private Glows() {
   }

   public static RenderType of(Identifier t) {
      return Types.glow(t);
   }

   /** Light added to what is behind it. Its picture is {@code textures/fx/light/}: the same one, darkened where it is see-through. */
   public static RenderType light(Identifier t) {
      return LIGHT.computeIfAbsent(t, k -> {
         RenderType r = RenderTypes.energySwirl(k.withPath(k.getPath().replace("textures/fx/", "textures/fx/light/")), 0.0F, 0.0F);
         ADDS.add(r);
         return r;
      });
   }

   static boolean adds(RenderType t) {
      return ADDS.contains(t);
   }
}
