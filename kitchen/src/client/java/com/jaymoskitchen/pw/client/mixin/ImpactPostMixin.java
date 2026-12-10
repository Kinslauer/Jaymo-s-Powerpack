package com.jaymoskitchen.pw.client.mixin;

import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A heavy blow landed close: the brief impact frame post-effect (see FieryFeedback). */
@Mixin(GameRenderer.class)
abstract class ImpactPostMixin {
	@Shadow
	public abstract List<Identifier> getRequestedPostEffects();

	@Inject(method = "update", at = @At("TAIL"))
	private void jaymoskitchen$impactPost(DeltaTracker delta, CallbackInfo ci) {
		Identifier impact = com.jaymoskitchen.pw.client.combat.FieryFeedback.effect();
		if (impact != null && !this.getRequestedPostEffects().contains(impact)) {
			this.getRequestedPostEffects().add(impact);
		}
	}
}
