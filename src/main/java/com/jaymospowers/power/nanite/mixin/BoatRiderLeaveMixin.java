package com.jaymospowers.power.nanite.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Someone riding in a friend's boat form (see BoatRide) leaving the game: out of the boat first. (The game takes
 * whatever a leaving player rides away with them, which would be the friend.)
 */
@Mixin(PlayerList.class)
public abstract class BoatRiderLeaveMixin {
	@Inject(method = "remove", at = @At("HEAD"))
	private void jaymospowers$outOfTheBoat(final ServerPlayer player, final CallbackInfo ci) {
		if (player.getVehicle() instanceof Player) {
			player.stopRiding();
		}
	}
}
