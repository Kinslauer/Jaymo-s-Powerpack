package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.EchoesClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** What an echo's figure wore ({@link EchoesClient}) is as grey and see-through as the figure. */
@Mixin(EquipmentLayerRenderer.class)
abstract class EchoArmorMixin {
	private static final String LAYERS = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;"
		+ "Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";

	@WrapOperation(method = LAYERS, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private RenderType jaymoskingdoms$echoArmour(Identifier texture, Operation<RenderType> original, @Local(argsOnly = true) Object state) {
		return EchoesClient.shownOn(state) < 0.0F ? original.call(texture) : RenderTypes.entityTranslucent(texture);
	}

	@ModifyArg(method = LAYERS, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;"
		+ "Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"),
		index = 6)
	private int jaymoskingdoms$echoArmourTint(int color, @Local(argsOnly = true) Object state) {
		float shown = EchoesClient.shownOn(state);
		return shown < 0.0F ? color : EchoesClient.tinted(color, shown);
	}
}
