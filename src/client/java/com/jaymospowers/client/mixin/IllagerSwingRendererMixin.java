package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.ChargedPunchPose;
import com.jaymospowers.client.fight.MobSwingPose;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IllagerRenderer.class)
abstract class IllagerSwingRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/monster/illager/AbstractIllager;Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;F)V", at = @At("TAIL"))
	private void jaymospowers$stroke(AbstractIllager entity, IllagerRenderState state, float partial, CallbackInfo ci) {
		MobSwingPose.extract(entity, state, partial);
		ChargedPunchPose.extract(entity, state, partial);
	}
}
