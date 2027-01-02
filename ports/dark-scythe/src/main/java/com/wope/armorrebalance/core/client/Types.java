package com.wope.armorrebalance.core.client;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

final class Types {
   private Types() {
   }

   static RenderType glow(Identifier t) {
      return RenderTypes.entityTranslucentEmissive(t);
   }

   /** Which way glowing faces look, so that the sun's side doesn't shade them: up, where both lights come from. */
   static Vector3f lit() {
      return new Vector3f(0.0F, 1.0F, 0.0F);
   }
}
