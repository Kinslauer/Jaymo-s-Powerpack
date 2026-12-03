package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.KarmaLook;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Karma's marks (Andy's pick A1) over your own first-person arm (see KarmaLook). */
@Mixin(AvatarRenderer.class)
abstract class KarmaHandMixin {
	@Inject(method = "renderHand", at = @At("TAIL"))
	private void jaymoskingdoms$karmaHand(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, Identifier skinTexture, ModelPart arm,
		boolean hasSleeve, CallbackInfo ci) {
		KarmaLook.firstPersonHand(poseStack, collector, lightCoords, arm, ((AvatarRenderer<?>) (Object) this).getModel());
	}
}
