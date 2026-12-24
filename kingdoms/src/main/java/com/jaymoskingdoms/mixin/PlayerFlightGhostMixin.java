package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.SolmeriFlight;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Solmeri flying fast enough to smash through what's ahead ({@link SolmeriFlight#ghosts}) goes on through it this tick
 * instead of stopping at it (Viltrumite Flight's own way, ported with its author's leave). A player's tick sets whether they
 * pass through blocks first thing (only spectators do), so this comes after that and before they move. On their own
 * client the throttle is the one they fly by ({@link SolmeriFlight#localThrottle}); on the server, the one they last sent.
 */
@Mixin(Player.class)
abstract class PlayerFlightGhostMixin {
	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;tick()V"))
	private void jaymoskingdoms$throughWalls(CallbackInfo ci) {
		Player player = (Player)(Object)this;
		float throttle = player.level().isClientSide() && player.isLocalPlayer() ? SolmeriFlight.localThrottle : SolmeriFlight.throttle(player);
		if (SolmeriFlight.ghosts(player, throttle)) {
			player.noPhysics = true;
		}
	}
}
