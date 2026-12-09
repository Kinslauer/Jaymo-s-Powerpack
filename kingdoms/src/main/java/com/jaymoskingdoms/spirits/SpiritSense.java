package com.jaymoskingdoms.spirits;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Spirits sense each other (Andy, 2026-12-08, spirit-stands pick f7: "Every spirit remarks (or the Quiet One stirs) when
 * another keeper's spirit is out within 24 blocks"). Every {@link #EVERY} ticks, for each player with a spirit: if another
 * keeper (a player, or one of the folk) has theirs out within {@link #RANGE} blocks, the spirit says so
 * ({@code spirit.jaymoskingdoms.<id>.sense.<n>}), once per other keeper in {@link #AGAIN} ticks. The Quiet One says nothing:
 * it turns towards them (its arm reaches, if out) and its keeper alone hears a low chime. A Reaper has its own remarks
 * ({@code grue.reaper}); the Grue's spirit says nothing of its own.
 */
public final class SpiritSense {
	static final double RANGE = 24.0;
	static final int EVERY = 40;
	static final long AGAIN = 6000L;

	/** Per keeper, per other keeper, the game time it may be remarked on again. */
	private static final Map<UUID, Map<UUID, Long>> SENSED = new HashMap<>();

	private SpiritSense() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpiritSense::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENSED.clear());
	}

	static void forget(UUID id) {
		SENSED.remove(id);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			SpiritState mine = Spirits.state(player);
			if (mine == null || player.isSpectator() || !player.isAlive() || Grue.taken(player) || Grue.born(mine)) {
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			Map<UUID, Long> seen = SENSED.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
			seen.values().removeIf(t -> t < now);
			LivingEntity found = null;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
				e -> e != player && e.isAlive() && e.distanceTo(player) <= RANGE && Spirits.out(e))) {
				if (!seen.containsKey(e.getUUID())) {
					found = e;
				}
				seen.put(e.getUUID(), now + AGAIN);
			}
			if (found != null) {
				sense(level, player, mine, found);
			}
		}
	}

	private static void sense(ServerLevel level, ServerPlayer player, SpiritState mine, LivingEntity other) {
		if (mine.kind() != Spirits.QUIET) {
			SpiritVoice.say(player, "sense");
			return;
		}
		// (the Quiet One only stirs)
		if (mine.out()) {
			Spirits.show(player, Poses.SENSE, Math.min(SpiritState.MAX_REACH, player.distanceTo(other) * 0.25));
		}
		player.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.AMETHYST_BLOCK_RESONATE), SoundSource.PLAYERS,
			player.getX(), player.getY(), player.getZ(), 0.5F, 0.5F, level.getRandom().nextLong()));
	}
}
