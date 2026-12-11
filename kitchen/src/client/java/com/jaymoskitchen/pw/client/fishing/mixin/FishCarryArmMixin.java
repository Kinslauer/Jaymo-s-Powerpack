package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.client.fishing.FishCarryPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The arm holding a live fish up ({@link FishCarryPose#arms}), in third person. */
@Mixin(value = HumanoidModel.class, priority = 1100)
abstract class FishCarryArmMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void jaymoskitchen$fishArm(HumanoidRenderState state, CallbackInfo ci) {
		FishCarryPose.arms((HumanoidModel<?>) (Object) this, state);
	}
}
