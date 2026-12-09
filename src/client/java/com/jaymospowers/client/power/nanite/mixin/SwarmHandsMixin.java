package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.SwarmRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** As a swarm you have no hands: no hitting, breaking, placing or using items until you pull back together. */
@Mixin(Minecraft.class)
public abstract class SwarmHandsMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmNoAttack(final CallbackInfoReturnable<Boolean> cir) {
		if (this.player != null && SwarmRules.flying(this.player)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmNoBreaking(final boolean down, final CallbackInfo ci) {
		if (this.player != null && SwarmRules.flying(this.player)) {
			ci.cancel();
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmNoUsing(final CallbackInfo ci) {
		if (this.player != null && SwarmRules.flying(this.player)) {
			ci.cancel();
		}
	}
}
