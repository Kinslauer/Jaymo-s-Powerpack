package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.EchoesClient;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The coloured layers drawn over a body (a villager's clothes, a sheep's wool) are as grey and see-through on an echo's figure. */
@Mixin(RenderLayer.class)
abstract class EchoLayerMixin {
	private static final String COLOURED = "renderColoredCutoutModel(Lnet/minecraft/client/model/Model;Lnet/minecraft/resources/Identifier;"
		+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;II)V";
	private static final String SUBMIT_MODEL = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;"
		+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V";

	@ModifyArg(method = COLOURED, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 3)
	private static RenderType jaymoskingdoms$echoLayerType(RenderType type, @Local(argsOnly = true) LivingEntityRenderState state,
		@Local(argsOnly = true) Identifier texture) {
		return EchoesClient.shownOn(state) < 0.0F ? type : RenderTypes.entityTranslucent(texture);
	}

	@ModifyArg(method = COLOURED, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 6)
	private static int jaymoskingdoms$echoLayerTint(int color, @Local(argsOnly = true) LivingEntityRenderState state) {
		float shown = EchoesClient.shownOn(state);
		return shown < 0.0F ? color : EchoesClient.tinted(color, shown);
	}
}
