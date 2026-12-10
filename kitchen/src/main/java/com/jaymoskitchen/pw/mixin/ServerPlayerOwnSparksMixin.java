package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.OwnSparks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A player's crit and enchanted-hit stars ({@code crit}, {@code magicCrit}) go to everyone watching the foe but the
 * player who struck ({@link OwnSparks}).
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerOwnSparksMixin {
	@WrapOperation(method = {"crit", "magicCrit"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerChunkCache;sendToTrackingPlayersAndSelf(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/network/protocol/Packet;)V"))
	private void jaymoskitchen$notToSelf(ServerChunkCache chunks, Entity self, Packet<? super ClientGamePacketListener> packet,
		Operation<Void> original) {
		chunks.sendToTrackingPlayers(self, packet);
	}
}
