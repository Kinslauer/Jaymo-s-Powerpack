package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.HairCuts;
import com.jaymoskingdoms.client.HairCover;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.conczin.mca.client.render.layer.HairLayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Beards share the bangs texture. Under headgear let MCA tint just the beard artwork. */
@Mixin(HairLayer.class)
abstract class McaHoodHairMixin {
	@ModifyExpressionValue(method = "renderFinal", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/client/render/VillagerVisuals;layeredHair(Lnet/conczin/mca/resources/data/skin/LayeredHair$Category;)Ljava/lang/String;"))
	private @Nullable String jaymoskingdoms$beardOnly(@Nullable String layer, PoseStack pose, SubmitNodeCollector collector, int light, HumanoidRenderState state) {
		if (layer == null || layer.isBlank() || !HairCover.covered(state)) {
			return layer;
		}
		int stage = HairCuts.beardOf(layer);
		return stage > HairCuts.NO_BEARD && stage < HairCuts.BEARD_TEXTURES.length ? HairCuts.BEARD_TEXTURES[stage] : "";
	}
}
