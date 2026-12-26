package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.whaling.GreatWhale;
import com.jaymoskingdoms.whaling.Whaling;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;

/**
 * Whales passing in season (Andy's ocean picks, 2026-12-26). Great whales winter in warm seas and feed in cold ones, so
 * twice a year the open sea has pods going the same way: north in spring, south in autumn. One comes up from behind a
 * player who's out there ({@link OpenSea#out}), swims by, blowing every half minute or so, and goes on out of sight
 * ({@link GreatWhale#travels}). In summer and winter whales are met only where they always were, in the deeps.
 */
final class WhalePods {
	/** How often (ticks) each player at sea is looked at, and the chance a pod comes by then. */
	static final int CHECK_TICKS = 600;
	static final float CHANCE = 0.2F;
	static final int LEAST = 3, MOST = 5;
	/** None comes while a great whale is this near. */
	static final double QUIET = 160.0;
	/** How far off (blocks) it's first there, tried farthest first, and how far to one side it passes. */
	static final int[] OFF = {104, 88, 72, 56};
	static final int ASIDE_LEAST = 10, ASIDE_MOST = 36;
	/** The water it needs (blocks), how deep it comes in, and how far apart its whales swim. */
	static final int DEEP = 16, DOWN = 11;
	static final double APART = 9.0;
	/** The ways it goes (yaw): north and south. */
	static final float NORTH = 180.0F, SOUTH = 0.0F;

	private WhalePods() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WhalePods::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(Level.OVERWORLD);
		if (level == null || level.getGameTime() % CHECK_TICKS != 211) {
			return;
		}
		String season = KitchenCompat.season(level);
		if (!"spring".equals(season) && !"autumn".equals(season)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (level.getRandom().nextFloat() < CHANCE && OpenSea.out(level, player)) {
				come(level, player, false);
			}
		}
	}

	/** Sends a pod by {@code player}, if there's room for one ({@code asked}: a gamemaster's, whatever the season and whales about). */
	static boolean come(ServerLevel level, ServerPlayer player, boolean asked) {
		if (!asked && !level.getEntitiesOfClass(GreatWhale.class, player.getBoundingBox().inflate(QUIET, 64.0, QUIET), GreatWhale::isAlive).isEmpty()) {
			return false;
		}
		RandomSource random = level.getRandom();
		float way = "autumn".equals(KitchenCompat.season(level)) ? SOUTH : NORTH;
		int from = way == NORTH ? 1 : -1;
		for (int off : OFF) {
			int side = random.nextBoolean() ? 1 : -1;
			for (int half = 0; half < 2; half++, side = -side) {
				int x = player.getBlockX() + side * (ASIDE_LEAST + random.nextInt(ASIDE_MOST - ASIDE_LEAST + 1));
				int z = player.getBlockZ() + from * off;
				if (OpenSea.deep(level, x, z, DEEP)) {
					return pod(level, x, z, from, way, random) > 0;
				}
			}
		}
		return false;
	}

	/** A pod at (x, z), all of one kind, strung out behind its leader. */
	private static int pod(ServerLevel level, int x, int z, int from, float way, RandomSource random) {
		int kind = random.nextInt(GreatWhale.LOOKS), count = LEAST + random.nextInt(MOST - LEAST + 1), out = 0;
		for (int i = 0; i < count; i++) {
			int px = x + (int)Math.round((i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * APART), pz = z + from * (int)Math.round((i + 1) / 2 * APART * 0.7);
			if (i > 0 && !OpenSea.deep(level, px, pz, DEEP)) {
				continue;
			}
			GreatWhale whale = Whaling.GREAT_WHALE.create(level, EntitySpawnReason.EVENT);
			if (whale == null) {
				continue;
			}
			BlockPos at = new BlockPos(px, Stacked.seaLevel(level) - DOWN, pz);
			whale.snapTo(px + 0.5, at.getY(), pz + 0.5, way, 0.0F);
			whale.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			whale.becomes(kind);
			whale.travels(way);
			if (level.addFreshEntity(whale)) {
				out++;
			}
		}
		return out;
	}
}
