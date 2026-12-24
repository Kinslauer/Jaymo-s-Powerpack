package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.SolmeriFlight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Solmeri flying fast enough to smash through what's ahead ({@link SolmeriFlight#ghosts}) goes on through it instead of
 * stopping at it (Viltrumite Flight's own way, ported with its author's leave): as a player moves, they pass through blocks
 * for that move. A player's next tick sets it back (only spectators keep it). On their own client the throttle is the one
 * they fly by ({@link SolmeriFlight#localThrottle}); on the server, the one they last sent.
 */
@Mixin(Entity.class)
abstract class PlayerFlightGhostMixin {
	@Inject(method = "move", at = @At("HEAD"))
	private void jaymoskingdoms$throughWalls(MoverType type, Vec3 movement, CallbackInfo ci) {
		if (!((Object)this instanceof Player player) || player.noPhysics) {
			return;
		}
		float throttle = player.level().isClientSide() && player.isLocalPlayer() ? SolmeriFlight.localThrottle : SolmeriFlight.throttle(player);
		if (SolmeriFlight.ghosts(player, throttle)) {
			player.noPhysics = true;
		}
	}
}
