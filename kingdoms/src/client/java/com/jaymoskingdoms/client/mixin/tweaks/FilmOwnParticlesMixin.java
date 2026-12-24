package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a lore film plays, the people and animals of the place are put by on this screen
 * ({@link LoreFilmClient#hides}), and so is what the world sends to be drawn round them: a villager's green sparkles
 * at work, a healer's stars, hung in the air where nobody is seen. A film's own particles are made on this game and
 * never come from the server, and the place's own blocks (a torch, a chimney's fire) make theirs on this game too, so
 * both go on. Nothing changes in the world: the particles are only not drawn here.
 */
@Mixin(ClientPacketListener.class)
abstract class FilmOwnParticlesMixin {
	@Inject(method = "handleParticleEvent", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
	private void jaymoskingdoms$filmOwnParticles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
		if (LoreFilmClient.locked()) {
			ci.cancel();
		}
	}
}
