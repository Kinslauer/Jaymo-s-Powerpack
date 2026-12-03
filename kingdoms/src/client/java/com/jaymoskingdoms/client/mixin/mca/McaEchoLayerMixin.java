package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.EchoesClient;
import com.llamalad7.mixinextras.sugar.Local;
import net.conczin.mca.client.render.layer.VillagerLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** An echo's figure of an MCA villager ({@link EchoesClient}): its skin, clothes and hair grey and see-through like the rest of it. */
@Mixin(VillagerLayer.class)
abstract class McaEchoLayerMixin {
	private static final String RENDER_MODEL = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I"
		+ "Lnet/minecraft/client/model/HumanoidModel;ILnet/minecraft/resources/Identifier;IZZLnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V";

	@ModifyArg(method = RENDER_MODEL, at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/client/render/layer/VillagerLayer;getRenderLayer(Lnet/minecraft/resources/Identifier;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"),
		index = 1)
	private boolean jaymoskingdoms$echoTranslucent(boolean translucent, @Local(argsOnly = true) HumanoidRenderState state) {
		return translucent || EchoesClient.shownOn(state) >= 0.0F;
	}

	@ModifyArg(method = RENDER_MODEL, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;"
		+ "Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"),
		index = 6)
	private int jaymoskingdoms$echoTint(int color, @Local(argsOnly = true) HumanoidRenderState state) {
		float shown = EchoesClient.shownOn(state);
		return shown < 0.0F ? color : EchoesClient.tinted(color, shown);
	}
}
