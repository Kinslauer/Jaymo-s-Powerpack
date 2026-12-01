package com.jaymospowers.mixin;

import com.jaymospowers.aether.cloudsea.SkyDrift;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every player's tick, on both sides, starts with the sky's drift (SkyDrift): who is drifting, their speed and their fall. */
@Mixin(Player.class)
abstract class SkyDriftMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymospowers$drift(CallbackInfo ci) {
		SkyDrift.tick((Player)(Object)this);
	}
}
