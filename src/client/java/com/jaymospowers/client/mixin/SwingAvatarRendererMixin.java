package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.SwingPose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A greatsword fighter's clip pose, read onto the render state ({@link SwingPose#extract}). */
@Mixin(AvatarRenderer.class)
abstract class SwingAvatarRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$swingPose(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		SwingPose.extract(entity, state, partialTicks);
	}
}
