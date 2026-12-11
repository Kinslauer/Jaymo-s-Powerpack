package com.jaymoskingdoms.client.mixin.illagerblood;

import com.jaymoskingdoms.client.IllagerPlayerBody;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your own hand in first person is the illager's when you are illager-born (IllagerPlayerBody#firstPerson). */
@Mixin(AvatarRenderer.class)
abstract class IllagerFirstPersonMixin {
	@Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$illagerHand(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, Identifier skinTexture, ModelPart arm,
		boolean hasSleeve, CallbackInfo ci) {
		boolean right = arm == ((AvatarRenderer<?>)(Object)this).getModel().rightArm;
		if (IllagerPlayerBody.firstPerson(poseStack, collector, lightCoords, right)) {
			ci.cancel();
		}
	}
}
