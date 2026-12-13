package com.jaymospowers.client.mixin;

import com.jaymospowers.client.EmoteFirstPerson;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * With First-person Model drawing your body in first person, its arms are shown while an emote plays (it hides them
 * whenever it draws the held-item hands instead), so the emote is seen on your own body, MCA's look and all.
 */
@Mixin(LivingEntityRenderer.class)
abstract class EmoteBodyArmsMixin {
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
	private void jaymospowers$emoteArms(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
		CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar)) {
			return;
		}
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || avatar.id != self.getId() || !FirstPersonCompat.bodyShown()) {
			return;
		}
		EmoteFirstPerson.Hands hands = EmoteFirstPerson.hands(self, 0.0F);
		if (hands != null && hands.k() > 0.0F || com.jaymospowers.client.combat.FirstPersonCombatStance.bodyMelee(self)) {
			FirstPersonCompat.showArms(avatar);
		}
	}
}
