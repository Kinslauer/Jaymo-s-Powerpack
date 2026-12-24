package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.SolmeriPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Solmeri's limbs in flight: the hover's idle loops, the cruise's flying loop, the sonic fists (see {@link SolmeriPose}). */
@Mixin(PlayerModel.class)
abstract class SolmeriPoseModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void jaymoskingdoms$solmeriLimbs(AvatarRenderState state, CallbackInfo ci) {
		SolmeriPose.pose((PlayerModel)(Object)this, state);
	}
}
