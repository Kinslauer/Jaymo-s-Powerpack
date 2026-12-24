package com.jaymoskingdoms.client.mixin.armors;

import com.jaymoskingdoms.client.ArmourFit;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import immersive_armors.client.render.entity.piece.LayerPiece;
import immersive_armors.client.render.entity.piece.Piece;
import immersive_armors.item.DyeableExtendedArmorItem;
import immersive_armors.item.ExtendedArmorItem;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Immersive Armors' layer pieces (GPL-3.0-only, by Conczin) on a body with a skin's outer layer are drawn clear of it,
 * and a chest layer on a woman MCA draws covers her breasts ({@link ArmourFit}).
 */
@Mixin(LayerPiece.class)
public abstract class LayerPieceMixin extends Piece {
	@Shadow
	protected static HumanoidModel buildDilatedModel(float dilation, float headDilation) {
		throw new AssertionError();
	}

	@Shadow
	protected abstract HumanoidModel getModel();

	@WrapOperation(method = "render", at = @At(value = "INVOKE",
		target = "Limmersive_armors/client/render/entity/piece/LayerPiece;getModel()Lnet/minecraft/client/model/HumanoidModel;"))
	private HumanoidModel jaymoskingdoms$clear(LayerPiece piece, Operation<HumanoidModel> original, @Local(argsOnly = true) HumanoidRenderState state) {
		HumanoidModel model = original.call(piece);
		return ArmourFit.skinned(state) ? jaymoskingdoms$cleared(model) : model;
	}

	@Unique
	private static HumanoidModel jaymoskingdoms$cleared(HumanoidModel model) {
		return (HumanoidModel) ArmourFit.cleared(model, (body, head) -> buildDilatedModel(body, head));
	}

	@ModifyReturnValue(method = "render", at = @At("RETURN"))
	private int jaymoskingdoms$breasts(int order, @Local(argsOnly = true) PoseStack matrices, @Local(argsOnly = true) SubmitNodeCollector collector,
		@Local(argsOnly = true, ordinal = 0) int light, @Local(argsOnly = true) HumanoidRenderState state, @Local(argsOnly = true) ItemStack stack,
		@Local(argsOnly = true) EquipmentSlot slot, @Local(argsOnly = true) HumanoidModel<HumanoidRenderState> posed) {
		if (slot != EquipmentSlot.CHEST || !(stack.getItem() instanceof ExtendedArmorItem item)) {
			return order;
		}
		float size = ArmourFit.breasts(posed);
		if (size <= 0.0F) {
			return order;
		}
		HumanoidModel model = ArmourFit.skinned(state) ? jaymoskingdoms$cleared(getModel()) : getModel();
		if (!model.body.visible) {
			return order;
		}
		ModelPart cover = ArmourFit.breastCover(posed, ArmourFit.coverDepth(ArmourFit.bodyDepth(model), size));
		if (cover == null) {
			return order;
		}
		float[] stretch = ArmourFit.breastStretch(size);
		matrices.pushPose();
		model.body.translateAndRotate(matrices);
		matrices.scale(stretch[0], stretch[1], stretch[2]);
		List<ModelPart> parts = List.of(cover);
		if (item instanceof DyeableExtendedArmorItem dyeable) {
			order = renderParts(matrices, collector, light, state, stack, item, parts, dyeable.getColor(stack), false, order);
			order = renderParts(matrices, collector, light, state, stack, item, parts, 0xFFFFFFFF, true, order);
		} else {
			order = renderParts(matrices, collector, light, state, stack, item, parts, 0xFFFFFFFF, false, order);
		}
		matrices.popPose();
		return order;
	}
}
