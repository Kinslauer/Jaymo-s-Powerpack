package com.wope.armorrebalance.core.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.player.AbstractClientPlayer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.PlayerSkin.Model;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.joml.Vector3f;

final class MoveLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
   private final ModelPart wide = body(false);
   private final ModelPart slim = body(true);

   MoveLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
      super(parent);
   }

   private static ModelPart body(boolean slim) {
      return PlayerModel.createMesh(CubeDeformation.NONE, slim).getRoot().bake(64, 64);
   }

   public void render(
      PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer p, float swing, float amount, float pt, float age, float yaw, float pitch
   ) {
      if (!p.isInvisible() && !p.isSpectator()) {
         Fighter f = Fighters.of(p);
         if (f != null) {
            if (Poser.alone(p)) {
               PlayerModel<AbstractClientPlayer> m = (PlayerModel<AbstractClientPlayer>)this.getParentModel();
               ModelPart b = p.getSkin().model() == Model.SLIM ? this.slim : this.wide;
               VertexConsumer vc = buffers.getBuffer(RenderTypes.entityTranslucent(p.getSkin().texture()));
               int over = LivingEntityRenderer.getOverlayCoords(p, 0.0F);
               limb(b, "right_arm", "right_sleeve", p.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), m.rightArm, pose, vc, light, over);
               limb(b, "left_arm", "left_sleeve", p.isModelPartShown(PlayerModelPart.LEFT_SLEEVE), m.leftArm, pose, vc, light, over);
               limb(b, "right_leg", "right_pants", p.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG), m.rightLeg, pose, vc, light, over);
               limb(b, "left_leg", "left_pants", p.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG), m.leftLeg, pose, vc, light, over);
            }

            float k = f.trail(pt);
            if (!(k <= 0.0F) && Fighters.TRAIL.get()) {
               Vector3f[][] rim = Trail.rim(f, pt, false);
               boolean left = Poser.left(p);

               for (Vector3f[] r : rim) {
                  for (Vector3f v : r) {
                     v.set((left ? v.x : -v.x) / 16.0F, (24.0F - v.y) / 16.0F, v.z / 16.0F);
                  }
               }

               Trail.draw(rim, f.shape.colour, k, pose.last().pose(), buffers);
            }
         }
      }
   }

   private static void limb(ModelPart b, String inner, String outer, boolean both, ModelPart from, PoseStack pose, VertexConsumer vc, int light, int over) {
      for (String n : both ? new String[]{inner, outer} : new String[]{inner}) {
         ModelPart part = b.getChild(n);
         part.copyFrom(from);
         part.visible = true;
         part.render(pose, vc, light, over);
      }
   }
}
