package com.jaymospowers.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Your own crit and enchanted-hit stars, which your client makes as your swing lands, aren't made: a player's own blow
 * throws no sparks in their view ({@code combat.OwnSparks}). Everyone else still sees them (the server sends them on).
 */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerOwnSparksMixin {
	@Inject(method = {"crit", "magicCrit"}, at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noOwnStars(Entity target, CallbackInfo ci) {
		ci.cancel();
	}
}
