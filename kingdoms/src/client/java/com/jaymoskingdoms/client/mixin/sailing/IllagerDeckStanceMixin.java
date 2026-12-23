package com.jaymoskingdoms.client.mixin.sailing;

import com.jaymoskingdoms.ShipLife;
import com.jaymoskingdoms.client.sailing.DeckStance;
import net.minecraft.client.renderer.entity.IllagerRenderer;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pillagers crewing a ship stand and stride about her deck, as other crews do ({@link DeckStance}), and have their arms
 * free (neither folded nor at a crossbow) for what they're at there ({@link ShipLife#DOING}).
 */
@Mixin(IllagerRenderer.class)
abstract class IllagerDeckStanceMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/monster/illager/AbstractIllager;Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$onDeck(AbstractIllager illager, IllagerRenderState state, float partialTicks, CallbackInfo ci) {
		if (DeckStance.onFoot(illager)) {
			state.isRiding = false;
			DeckStance.stride(illager, state);
		}
		if (illager.getAttachedOrElse(ShipLife.DOING, 0) > 0) {
			state.armPose = AbstractIllager.IllagerArmPose.NEUTRAL;
		}
	}
}
