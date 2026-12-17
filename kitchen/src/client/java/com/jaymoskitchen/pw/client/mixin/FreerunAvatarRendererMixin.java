package com.jaymoskitchen.pw.client.mixin;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The slide's lie-back (after the player's own fields, see RunPose) and a swing's lead foot (see LeadFoot). The dodge
 * (EvadePose) is DodgeAvatarRendererMixin's: drawn from both, it turned and rolled the body twice and sank it.
 */
@Mixin(AvatarRenderer.class)
abstract class FreerunAvatarRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$freerunAvatar(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.freerun.RunPose.extractAvatar(entity, state, partialTicks);
		// and which foot leads the swing (see LeadFoot)
		com.jaymoskitchen.pw.client.combat.LeadFoot.extract(entity, state);
		// and the blade over to the off hand when only that hand holds it (see WeaponStabPose)
		com.jaymoskitchen.pw.client.freerun.WeaponStabPose.extractAvatar(entity, state, partialTicks);
	}
}
