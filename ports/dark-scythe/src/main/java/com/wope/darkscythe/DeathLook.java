package com.wope.darkscythe;

import com.wope.armorrebalance.core.client.Mesh.Bone;
import com.wope.armorrebalance.hero.client.Look;
import com.wope.darkscythe.core.client.Models;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class DeathLook extends Look {
   private DeathLook() {
      super(8.0F, 2.0F, 8.0F, 165.0F);
   }
   public static void setup(FMLClientSetupEvent e) {
      Models.look = new DeathLook();
   }

   protected Matrix4f move(Bone b, ItemStack s, float time) {
      return b.name.equals("star") ? about(b.pivot, 0.0F, time * 0.05F % (float) (Math.PI * 2), 0.0F) : null;
   }

   protected boolean shown(Bone b, ItemStack s) {
      return !DeathShows.away(Models.holder(s));
   }
}
