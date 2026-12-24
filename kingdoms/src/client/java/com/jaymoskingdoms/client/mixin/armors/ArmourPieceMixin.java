package com.jaymoskingdoms.client.mixin.armors;

import com.jaymoskingdoms.client.ArmourFit;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import immersive_armors.client.render.entity.piece.CapePiece;
import immersive_armors.client.render.entity.piece.GearPiece;
import immersive_armors.client.render.entity.piece.ItemPiece;
import immersive_armors.client.render.entity.piece.LayerPiece;
import immersive_armors.client.render.entity.piece.ModelPiece;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Every Immersive Armors piece (GPL-3.0-only, by Conczin) is posed from the body it's drawn on ({@link ArmourFit#posed}):
 * on a body MCA draws, from MCA's armour model for it. A helmet is scaled about the neck with MCA's head size.
 */
@Mixin({LayerPiece.class, ModelPiece.class, GearPiece.class, CapePiece.class, ItemPiece.class})
public abstract class ArmourPieceMixin {
	@WrapMethod(method = "render")
	private int jaymoskingdoms$fitted(PoseStack matrices, SubmitNodeCollector collector, int light, HumanoidRenderState state, ItemStack stack,
		float tickDelta, EquipmentSlot slot, HumanoidModel<HumanoidRenderState> armorModel, int order, Operation<Integer> original) {
		HumanoidModel<HumanoidRenderState> posed = ArmourFit.posed(state, armorModel);
		float head = slot == EquipmentSlot.HEAD ? ArmourFit.headScale(posed) : 1.0F;
		if (head == 1.0F) {
			return original.call(matrices, collector, light, state, stack, tickDelta, slot, posed, order);
		}
		matrices.pushPose();
		matrices.scale(head, head, head);
		try {
			return original.call(matrices, collector, light, state, stack, tickDelta, slot, posed, order);
		} finally {
			matrices.popPose();
		}
	}
}
