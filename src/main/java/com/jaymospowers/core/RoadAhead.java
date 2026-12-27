package com.jaymospowers.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/**
 * Land straight ahead of someone moving fast is made and loaded before the land beside and behind them. The game fills a
 * player's view in rings, a chunk behind as soon as one ahead, so most of what it made for a fast flight was already out
 * of the way when it was done. On a cloud test server a flight into new land got about 20 blocks a second for 13 before,
 * at the same 20 ticks a second and with no more land made.
 * <p>
 * Every {@link #EVERY} ticks a fast mover's way is held with a line of short tickets ({@link #ROAD}), each a little less
 * urgent than the last: a chunk's ticket level is also its place in the queue. They load land and run nothing on it.
 */
public final class RoadAhead {
	/** how often, in ticks, each player's way is looked at */
	static final int EVERY = 10;
	/** chunks ahead that are asked for */
	static final int CHUNKS = 8;
	/** blocks a tick over the ground (10 blocks a second; sprinting is 5.6) that count as moving fast */
	static final double FAST = 0.5;
	/** more than this many blocks a tick is a teleport */
	static final double JUMP = 20.0;
	/** how long, in ticks, someone slowed or held at the edge of the land keeps the way they were going */
	static final int KEEP = 100;
	/** outlives the next look by enough for a slow tick or two */
	private static final TicketType ROAD = new TicketType(40L, TicketType.FLAG_LOADING);

	private static final Map<UUID, Way> WAYS = new HashMap<>();

	private RoadAhead() {
	}

	/** Where a player was at the last look, which way they were going fast (unit x, z; both 0 for none), and until when it holds. */
	private static final class Way {
		private ServerLevel level;
		private double x, z, dx, dz;
		private int until;
	}

	/** One chunk of the way and how wide the land round it is asked for with it. */
	record Stretch(ChunkPos at, int radius) {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(RoadAhead::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAYS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAYS.clear());
	}

	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		final int view = server.getPlayerList().getViewDistance(), sim = server.getPlayerList().getSimulationDistance();
		for (final ServerPlayer player : server.getPlayerList().getPlayers()) {
			look(player, server.getTickCount(), view, sim);
		}
	}

	/** Sees which way {@code player} has gone since the last look and holds the land ahead of them ({@code view} and {@code sim}: the server's distances). */
	static void look(final ServerPlayer player, final int now, final int view, final int sim) {
		final ServerLevel level = player.level();
		final Way way = WAYS.computeIfAbsent(player.getUUID(), id -> new Way());
		final double dx = player.getX() - way.x, dz = player.getZ() - way.z, far = Math.sqrt(dx * dx + dz * dz);
		final boolean same = way.level == level && far <= JUMP * EVERY;
		way.level = level;
		way.x = player.getX();
		way.z = player.getZ();
		if (!same || player.isSpectator()) {
			way.until = 0;
			return;
		}
		if (far >= FAST * EVERY) {
			way.dx = dx / far;
			way.dz = dz / far;
			way.until = now + KEEP;
		} else if (now > way.until) {
			return;
		}
		for (final Stretch s : stretches(way.x, way.z, way.dx, way.dz, view, sim)) {
			level.getChunkSource().addTicketWithRadius(ROAD, s.at(), s.radius());
		}
	}

	/**
	 * The way from {@code x, z} along the unit vector {@code dx, dz}. A player's own chunk is asked for as urgently as a
	 * ticket of radius {@code sim + 2}, and each ring out one less; along the way it falls by one in two chunks instead.
	 * Nothing past a chunk or two over the view is asked for.
	 */
	static List<Stretch> stretches(final double x, final double z, final double dx, final double dz, final int view, final int sim) {
		final List<Stretch> all = new ArrayList<>(CHUNKS);
		for (int i = 1; i <= CHUNKS && i <= view; i++) {
			final ChunkPos at = new ChunkPos(Mth.floor(x + dx * 16.0 * i) >> 4, Mth.floor(z + dz * 16.0 * i) >> 4);
			all.add(new Stretch(at, Math.max(0, Math.min(sim + 2 - i / 2, view + 2 - i))));
		}
		return all;
	}
}
