package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The trace a symbiote leaves (Andy's "Silk and fire" picks). Whoever has shaken one off, or been left by one, still carries a little
 * of it. It does nothing but show itself now and then, a fleck of black at the skin; but lightning striking them, if
 * they live, wakes it, and it comes back burnt clean: the white one. Dying is the end of it.
 */
public final class WebSymbioteTrace {
	/** A fleck shows this often (ticks). */
	private static final int SHOWS_EVERY = 1200;

	/** Carrying a trace. Saved; not kept through death. */
	public static final AttachmentType<Boolean> TRACE = AttachmentRegistry.create(JaymosPowers.id("web_symbiote_trace"), builder -> builder.persistent(Codec.BOOL));

	private WebSymbioteTrace() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % SHOWS_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (carrying(player) && player.isAlive() && !player.isSpectator()) {
					player.level().sendParticles(WebSymbiote.dust(0.8F), player.getX(), player.getY() + 0.9, player.getZ(), 4, 0.25, 0.3, 0.25, 0.0);
				}
			}
		});
	}

	public static boolean carrying(ServerPlayer player) {
		return Boolean.TRUE.equals(player.getAttached(TRACE)) && !WebSymbiote.isBonded(player);
	}

	/** One has just gone from {@code player}, alive: some of it stays. */
	static void leave(ServerPlayer player) {
		player.setAttached(TRACE, true);
	}

	/** Lightning struck {@code player} and they live: a trace in them wakes. True if there was one. */
	public static boolean struck(ServerPlayer player) {
		if (!carrying(player) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		player.removeAttached(TRACE);
		WebSymbiote.bond(player, player.position(), WebSymbioteStrain.WHITE);
		ServerLevel level = player.level();
		double x = player.getX(), y = player.getY() + 1.0, z = player.getZ();
		// the black boils off it in white flakes
		level.sendParticles(WebSymbiote.dust(1.4F), x, y, z, 30, 0.45, 0.9, 0.45, 0.02);
		level.sendParticles(new DustParticleOptions(WebSymbioteStrains.WHITE, 1.6F), x, y, z, 60, 0.5, 1.0, 0.5, 0.05);
		level.sendParticles(ParticleTypes.END_ROD, x, y, z, 24, 0.5, 0.9, 0.5, 0.06);
		level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4F, 0.6F);
		level.playSound(null, x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.6F);
		com.jaymospowers.core.Shakes.send(player, 0.8F);
		return true;
	}
}
