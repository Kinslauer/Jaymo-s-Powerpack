package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a lore film plays, the people and animals of the place are put by on this screen
 * ({@link LoreFilmClient#hides}), and so is what the world sends to be drawn round them: a villager's green sparkles
 * at work, a healer's stars, the hearts and puffs a creature is told to show, hung in the air where nobody is seen,
 * and the puff and noise of what they do to a block (a farmer filling a compost bin, bone meal, a block broken).
 * A film's own particles are made on this game and never come from the server, and the place's own blocks (a torch,
 * a chimney's fire) make theirs on this game too, so both go on. Nothing changes in the world: these are only not
 * drawn here. Players are left alone (what a player is told this way is more than a look), and so are a jukebox's
 * record starting and stopping and what the whole world hears (a record stopped unheard would play on).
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

	@Inject(method = "handleEntityEvent", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
	private void jaymoskingdoms$filmOwnShows(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		if (!LoreFilmClient.locked() || Minecraft.getInstance().level == null) {
			return;
		}
		Entity entity = packet.getEntity(Minecraft.getInstance().level);
		if (entity != null && !(entity instanceof Player) && LoreFilmClient.hides(entity)) {
			ci.cancel();
		}
	}

	@Inject(method = "handleLevelEvent", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
	private void jaymoskingdoms$filmOwnBlockPuffs(ClientboundLevelEventPacket packet, CallbackInfo ci) {
		if (LoreFilmClient.locked() && !packet.isGlobalEvent() && packet.getType() != LevelEvent.SOUND_PLAY_JUKEBOX_SONG
			&& packet.getType() != LevelEvent.SOUND_STOP_JUKEBOX_SONG) {
			ci.cancel();
		}
	}
}
