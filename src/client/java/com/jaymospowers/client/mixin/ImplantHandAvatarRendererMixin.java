package com.jaymospowers.client.mixin;

import com.jaymospowers.client.implant.ImplantLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An arm implant's bracer, and spring blades when they're out, on your own first-person hands (ImplantLayer). */
@Mixin(AvatarRenderer.class)
abstract class ImplantHandAvatarRendererMixin {
	@Inject(method = "renderHand", at = @At("TAIL"))
	private void jaymospowers$implantHand(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, Identifier skinTexture, ModelPart arm,
		boolean hasSleeve, CallbackInfo ci) {
		ImplantLayer.firstPersonHand(poseStack, collector, lightCoords, arm, ((AvatarRenderer<?>) (Object) this).getModel());
	}
}
