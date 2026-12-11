package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.HurtGrey;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Low on head or body, the world's colour drains (see HurtGrey). */
@Mixin(GameRenderer.class)
abstract class HurtGreyGameRendererMixin {
	@Shadow
	public abstract List<Identifier> getRequestedPostEffects();

	@Inject(method = "update", at = @At("TAIL"))
	private void jaymospowers$hurtGrey(DeltaTracker delta, CallbackInfo ci) {
		Identifier effect = HurtGrey.effect();
		if (effect != null && com.jaymospowers.client.PostEffectGuard.ok(effect) && !this.getRequestedPostEffects().contains(effect)) {
			this.getRequestedPostEffects().add(effect);
		}
		Identifier impact = com.jaymospowers.client.combat.FieryFeedback.effect();
		if (impact != null && com.jaymospowers.client.PostEffectGuard.ok(impact) && !this.getRequestedPostEffects().contains(impact)) {
			this.getRequestedPostEffects().add(impact);
		}
	}
}
