package com.jaymoskitchen.freerun;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.pw.freerun.Freerun;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Kitchen's freerun practice (Vanilla+, Andy 2026-12-10): with no skill tree, the freerun ranks rise by themselves the
 * more you climb and run. Every move tags the player {@link Freerun#XP_TAG}; each tag found is a point of practice, at
 * most one every {@link #POINT_EVERY_TICKS} so spamming one move doesn't rush it. Points make a practice level
 * ({@link #level}: the step from level L to L + 1 costs {@code 10 + 5L} points, up to {@link #MAX_LEVEL}), and the
 * level opens the ranks ({@link #rank}). A rank-up chimes softly, no text. Kept through death.
 */
public final class Practice {
	/** At most one practice point this often (ticks) per player. */
	public static final int POINT_EVERY_TICKS = 40;
	public static final int MAX_LEVEL = 25;

	/** The player's practice points (server, kept through death). */
	public static final AttachmentType<Integer> POINTS = AttachmentRegistry.create(JaymosKitchen.id("freerun_practice"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** Practice level each rank opens at, by perk: rank N needs the Nth level. */
	private static final Map<Freerun.Perk, int[]> RANKS = Map.of(
		Freerun.Perk.CLIMBER, new int[] {3, 6, 9},
		Freerun.Perk.FREERUNNER, new int[] {3, 7},
		Freerun.Perk.BACKFLIP, new int[] {5},
		Freerun.Perk.LEAP_OF_FAITH, new int[] {8},
		Freerun.Perk.AIR_ROLL, new int[] {8},
		Freerun.Perk.BAR_SWING, new int[] {12},
		Freerun.Perk.WALL_RUNNER, new int[] {12, 15});

	/** Server: game tick of each player's last point. */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Practice() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Practice::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	public static int points(Player player) {
		Integer points = player.getAttached(POINTS);
		return points == null ? 0 : points;
	}

	/** The practice level {@code points} make. */
	public static int levelOf(int points) {
		int level = 0;
		int cost = 10;
		while (level < MAX_LEVEL && points >= cost) {
			points -= cost;
			level++;
			cost = 10 + 5 * level;
		}
		return level;
	}

	public static int level(Player player) {
		return levelOf(points(player));
	}

	/** The player's rank in {@code perk}: how many of its levels their practice has reached. */
	public static int rank(Player player, Freerun.Perk perk) {
		int[] levels = RANKS.get(perk);
		if (levels == null) {
			return 0;
		}
		int level = level(player);
		int rank = 0;
		for (int need : levels) {
			if (level >= need) {
				rank++;
			}
		}
		return rank;
	}

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.entityTags().contains(Freerun.XP_TAG)) {
				continue;
			}
			player.removeTag(Freerun.XP_TAG);
			Long last = LAST.get(player.getUUID());
			if (last != null && now - last < POINT_EVERY_TICKS) {
				continue;
			}
			LAST.put(player.getUUID(), now);
			int before = points(player);
			int was = levelOf(before);
			player.setAttached(POINTS, before + 1);
			if (levelOf(before + 1) > was && opensRank(was + 1)) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP,
					SoundSource.PLAYERS, 0.35F, 1.4F);
			}
		}
	}

	/** Whether reaching {@code level} opens any rank. */
	private static boolean opensRank(int level) {
		for (int[] levels : RANKS.values()) {
			for (int need : levels) {
				if (need == level) {
					return true;
				}
			}
		}
		return false;
	}
}
