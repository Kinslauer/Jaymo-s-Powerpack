package com.jaymospowers.client.mixin;

import com.geckolib.renderer.GeoArmorRenderer;
import com.jaymospowers.client.ModelPoses;
import com.jaymospowers.client.WornPose;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * GeckoLib's armour (Fantasy Armor's sets) takes its pose from a plain model it animates itself as it's drawn, so it walked on
 * while the one in it fought, crawled or flinched. That model gets every pose the body has.
 */
@Mixin(value = GeoArmorRenderer.class, remap = false)
abstract class GeoArmorPoseMixin {
	@WrapOperation(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"),
		require = 0)
	private void jaymospowers$bodyPose(HumanoidModel<?> model, HumanoidRenderState state, Operation<Void> original) {
		original.call(model, state);
		WornPose.fit(model, state);
		ModelPoses.applyDrawn(model, state);
	}
}
