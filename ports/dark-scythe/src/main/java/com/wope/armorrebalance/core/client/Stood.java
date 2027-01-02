package com.wope.armorrebalance.core.client;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;

/** Who is being drawn, kept with what the game notes down about them: our poses ask more of them than it writes there. */
public record Stood(LivingEntity who, float pt) {
   private static final RenderStateDataKey<Stood> KEY = RenderStateDataKey.create(() -> "darkscythe: who is drawn");

   public static void put(LivingEntity e, EntityRenderState s, float pt, boolean needed) {
      s.setData(KEY, needed ? new Stood(e, pt) : null);
   }

   public static Stood of(EntityRenderState s) {
      return s.getData(KEY);
   }
}
