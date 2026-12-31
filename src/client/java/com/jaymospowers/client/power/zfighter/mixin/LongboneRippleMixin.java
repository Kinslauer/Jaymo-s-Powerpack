package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.farshore.LongboneRipple;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The ground gives on Longbone: the screen ripples, told each frame how far out the ripple is ({@link LongboneRipple}). */
@Mixin(GameRenderer.class)
abstract class LongboneRippleMixin {
	@Shadow
	@Final
	private List<PostChain> appliedPostEffects;

	@Shadow
	public abstract List<Identifier> getRequestedPostEffects();

	@Inject(method = "update", at = @At("TAIL"))
	private void jaymospowers$rippleAsk(DeltaTracker delta, CallbackInfo ci) {
		Identifier effect = LongboneRipple.effect();
		if (effect != null && com.jaymospowers.client.PostEffectGuard.ok(effect) && !this.getRequestedPostEffects().contains(effect)) {
			this.getRequestedPostEffects().add(effect);
		}
	}

	@Inject(method = "applyPostEffects", at = @At("HEAD"))
	private void jaymospowers$rippleWrite(CallbackInfo ci) {
		if (!this.appliedPostEffects.isEmpty()) {
			LongboneRipple.write(this.appliedPostEffects);
		}
	}
}
