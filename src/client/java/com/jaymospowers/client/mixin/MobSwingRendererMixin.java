package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.ChargedPunchPose;
import com.jaymospowers.client.fight.HandsPose;
import com.jaymospowers.client.fight.MobSwingPose;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidMobRenderer.class)
abstract class MobSwingRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;F)V", at = @At("TAIL"))
	private void jaymospowers$stroke(Mob entity, HumanoidRenderState state, float partial, CallbackInfo ci) {
		MobSwingPose.extract(entity, state, partial);
		HandsPose.extract(entity, state, partial);
		ChargedPunchPose.extract(entity, state, partial);
	}
}
