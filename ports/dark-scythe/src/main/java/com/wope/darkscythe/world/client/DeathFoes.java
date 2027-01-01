package com.wope.darkscythe.world.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.world.client.FoeLook;
import com.wope.darkscythe.world.DeathWorld;
import com.wope.darkscythe.world.Giant;
import com.wope.darkscythe.world.Risen;
import net.minecraft.client.Minecraft;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;

public final class DeathFoes {
   private DeathFoes() {
   }
   public static void looks(RegisterRenderers e) {
      e.registerEntityRenderer((EntityType)DeathWorld.RISEN.get(), DeathFoes.Bony::new);
      e.registerEntityRenderer((EntityType)DeathWorld.GIANT.get(), DeathFoes.Tall::new);
   }

   private static final class Bony extends FoeLook<Risen> {
      Bony(Context c) {
         super(c, "darkscythe:risen", 0.4);
      }

      protected boolean shows(Risen e, String bone) {
         return e.reaper() ? !bone.startsWith("sickle") : !bone.equals("scythe");
      }

      protected String over(Risen e) {
         return e.reaper() ? "carry" : null;
      }

      protected float how(Risen e, float t) {
         return 1.0F;
      }
   }

   private static final class Tall extends FoeLook<Giant> {
      Tall(Context c) {
         super(c, "darkscythe:giant", 1.8);
      }

      protected float size(Giant e) {
         return 1.4F;
      }

      protected String over(Giant e) {
         return "turn";
      }

      protected boolean shows(Giant e, String bone) {
         if (!bone.equals("throne") && !bone.equals("seat")) {
            return true;
         } else {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.player.getVehicle() == e && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
               ? !e.does("hour") && Math.abs(Mth.wrapDegrees(mc.player.getYRot() - e.yBodyRot)) < 45.0F
               : true;
         }
      }

      protected float how(Giant e, float t) {
         return e.steps(t);
      }

      public void render(Giant e, float yaw, float t, PoseStack pose, MultiBufferSource buffers, int light) {
         this.shadowRadius = (!e.does("rise") || e.step() >= 30) && (!e.isDeadOrDying() || e.deathTime <= 50) && (!e.does("ends") || e.step() <= 50) ? 1.8F : 0.0F;
         super.render(e, yaw, t, pose, buffers, light);
      }
   }
}
