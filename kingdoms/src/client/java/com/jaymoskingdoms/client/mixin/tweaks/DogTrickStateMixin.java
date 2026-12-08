package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.dog.DogTricksClient;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A dog's trick, look and what it carries, onto its render state after the wolf's own (so a sit or beg can sit it down). */
@Mixin(WolfRenderer.class)
abstract class DogTrickStateMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/wolf/Wolf;Lnet/minecraft/client/renderer/entity/state/WolfRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$dogTrick(Wolf wolf, WolfRenderState state, float partialTicks, CallbackInfo ci) {
		DogTricksClient.extract(wolf, state, partialTicks);
	}
}
