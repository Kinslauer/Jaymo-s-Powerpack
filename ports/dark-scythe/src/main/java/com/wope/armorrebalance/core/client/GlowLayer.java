package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;

final class GlowLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
   private static final EquipmentSlot[] SLOTS = new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};

   GlowLayer(RenderLayerParent<T, M> parent) {
      super(parent);
   }

   public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float swing, float amount, float pt, float age, float yaw, float pitch) {
      for (EquipmentSlot s : SLOTS) {
         Identifier of = e.getItemBySlot(s).getItem() instanceof ArmorItem a && a.getEquipmentSlot() == s ? Dress.of(e.getItemBySlot(s)) : null;
         if (of != null) {
            Mesh m = Mesh.get(of);
            if (m.glows) {
               ArmorModel.worn(
                  m,
                  Worn.stage(e.getItemBySlot(s)),
                  s,
                  (HumanoidModel<?>)this.getParentModel(),
                  e,
                  pt,
                  true,
                  pose,
                  buffers.getBuffer(Types.glow(m.glow)),
                  15728880,
                  OverlayTexture.NO_OVERLAY
               );
            }
         }
      }
   }
}
