package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.form.SwarmRules;
import com.jaymospowers.power.nanite.form.ThrustRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * On a server with flying switched off (allow-flight=false), a player who stays up in the air for a few
 * seconds gets kicked for flying. Thrusters and the scout swarm really do fly (and the grapple arm holds you up), so they're let through
 * (single player and LAN games allow flying anyway).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerFlightMixin {
	@Shadow
	public ServerPlayer player;

	@WrapOperation(method = "handlePlayerPositionChange", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;allowFlight()Z"))
	private boolean nanotech$naniteFlight(final MinecraftServer server, final Operation<Boolean> original) {
		return original.call(server) || ThrustRules.flying(this.player) || SwarmRules.flying(this.player) || com.jaymospowers.power.nanite.form.GrappleRules.grappling(this.player)
			|| com.jaymospowers.power.nanite.form.BackLegs.hanging(this.player); // (Andy's nanite suit pick r2) held on a wall by the legs
	}
}
