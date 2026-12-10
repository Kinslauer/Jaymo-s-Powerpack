package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.OwnSparks;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The crit and enchanted-hit stars of a player's own blow don't go to that player ({@link OwnSparks}); everyone else near still gets them. */
@Mixin(ServerLevel.class)
abstract class OwnSparksLevelMixin {
	// (every sendParticles, to everyone near or to one player, ends here, one player at a time)
	@Inject(method = "sendParticles(Lnet/minecraft/server/level/ServerPlayer;ZDDDLnet/minecraft/network/protocol/Packet;)Z", at = @At("HEAD"),
		cancellable = true)
	private void jaymoskitchen$ownSparks(ServerPlayer player, boolean overrideLimiter, double x, double y, double z, Packet<?> packet,
		CallbackInfoReturnable<Boolean> cir) {
		if (OwnSparks.hidden(player, packet)) {
			cir.setReturnValue(false);
		}
	}
}
