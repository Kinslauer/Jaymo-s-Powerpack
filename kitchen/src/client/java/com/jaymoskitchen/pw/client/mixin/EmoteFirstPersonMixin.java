package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.CarryPose;
import com.jaymoskitchen.pw.client.EmoteFirstPerson;
import com.jaymoskitchen.pw.client.LedgeClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The ] wheel's emotes in first person without First-person Model: their hands drawn in place of the usual ones while
 * they last ({@link EmoteFirstPerson}). With it, your body's own arms show the emote.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class EmoteFirstPersonMixin {
	@Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$emoteHands(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector, PlayerRenderState player,
		FirstPersonHandsAndItemsRenderState hands, CallbackInfo ci) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || player.avatarRenderState == null || hands.isScoping || LedgeClient.active()
			|| com.jaymoskitchen.pw.client.freerun.FreerunClient.clinging()) {
			return;
		}
		EmoteFirstPerson.Hands emote = EmoteFirstPerson.hands(self, partialTicks);
		if (emote == null || emote.k() <= 0.0F) {
			return;
		}
		if (com.jaymoskitchen.pw.client.power.web.FirstPersonCompat.bodyShown()) {
			// First-person Model draws your own body, MCA's look and all: the emote plays on its arms, as in third person
			// (shown for it, EmoteBodyArmsMixin), and the held-item hands step aside meanwhile
			ci.cancel();
			return;
		}
		poseStack.pushPose();
		// the same lag behind the view as the usual hands
		poseStack.rotateDegrees(Axis.XP, (hands.viewXRot - hands.xBob) * 0.1F);
		poseStack.rotateDegrees(Axis.YP, (hands.viewYRot - hands.yBob) * 0.1F);
		int light = player.avatarRenderState.lightCoords;
		HumanoidArm mainArm = self.getMainArm();
		for (HumanoidArm arm : HumanoidArm.values()) {
			EmoteFirstPerson.Place place = arm == mainArm ? emote.main() : emote.off();
			if (place == null) {
				continue;
			}
			poseStack.pushPose();
			EmoteFirstPerson.place(poseStack, place, emote.k(), arm, CarryPose.FIRST_PERSON_EQUIP);
			((CarryArmInvoker)this).jaymoskitchen$renderPlayerArm(poseStack, collector, light, CarryPose.FIRST_PERSON_EQUIP, 0.0F,
				arm == player.avatarRenderState.mainArm ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND, arm, player);
			poseStack.popPose();
		}
		poseStack.popPose();
		ci.cancel();
	}
}
