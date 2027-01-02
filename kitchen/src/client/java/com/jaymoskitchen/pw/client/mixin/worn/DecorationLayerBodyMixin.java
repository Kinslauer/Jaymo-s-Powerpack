package com.jaymoskitchen.pw.client.mixin.worn;

import com.jaymoskitchen.pw.client.WornView;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.world.item.DyeColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * Epic Knights' plumes, surcoats and the like have the body itself animated once more before they're drawn: whatever hangs on it after them
 * was where the game's own pose has it, and so were they. The body keeps the pose it has.
 * A surcoat's skirts hang over the thighs: in one stiff piece every step went through them.
 * What they draw is drawn later, the same parts for everyone who wears such a thing: each went where the last one drawn has it.
 */
@Pseudo
@Mixin(targets = "com.magistuarmory.client.render.entity.layer.ArmorDecorationLayer", remap = false)
abstract class DecorationLayerBodyMixin {
	/** Whose trunk it's on. */
	@Unique
	private static HumanoidModel<?> jaymoskitchen$body;
	@Unique
	private static HumanoidRenderState jaymoskitchen$state;

	@WrapOperation(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"),
		require = 0)
	private void jaymoskitchen$keepPose(HumanoidModel<?> body, HumanoidRenderState state, Operation<Void> original) {
		// (set up and posed just before the layers)
		jaymoskitchen$body = body;
		jaymoskitchen$state = state;
	}

	@WrapOperation(method = "renderDecoration(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IIIZ[Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/resources/Identifier;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;II)V"),
		require = 0)
	private void jaymoskitchen$whereItIs(SubmitNodeCollector collector, ModelPart part, PoseStack poses, RenderType type, int light, int overlay, UvMapping uv, int colour,
		int outline, Operation<Void> original) {
		poses.pushPose();
		part.translateAndRotate(poses);
		original.call(collector, WornView.worn(part, jaymoskitchen$body, jaymoskitchen$state)[0], poses, type, light, overlay, uv, colour, outline);
		poses.popPose();
	}

	@WrapOperation(method = "renderPiece",
		at = @At(value = "INVOKE", target = "Lcom/magistuarmory/client/render/entity/layer/ArmorDecorationLayer;renderPatterns(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IILjava/util/List;Z[Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/world/item/DyeColor;)V"),
		require = 0)
	private void jaymoskitchen$wherePatternsAre(@Coerce Object layer, PoseStack poses, SubmitNodeCollector collector, int light, int overlay, List<?> patterns, boolean foil,
		ModelPart[] parts, DyeColor colour, Operation<Void> original) {
		for (ModelPart part : parts) {
			poses.pushPose();
			part.translateAndRotate(poses);
			original.call(layer, poses, collector, light, overlay, patterns, foil, WornView.worn(part, jaymoskitchen$body, jaymoskitchen$state), colour);
			poses.popPose();
		}
	}
}
