package com.jaymospowers.power.darktide;

import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.Emotes;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The mirror shade (stylish combat patch 5, pick {@code dt-mirror}; Andy: "it should appear when you keep the meter
 * high"): an ascended Darktide user who holds the Flourish meter at its top two tiers ({@link #TIER} and up) for
 * {@link #HOLD_TICKS} has their own shadow rise beside them ({@link DarktideState#MIRROR}, drawn by every client as a
 * dark copy of them a beat behind). While it stands, every blow they land is played again by it {@link #DELAY} ticks
 * later on the same foe, for {@link #SHARE} of the blow, with a dark cut from where it stands. It sinks as soon as the
 * meter drops below {@link #TIER}.
 */
final class DarktideMirror {
	// ===== the knobs ================================================================================================
	static final int TIER = 5 - 1, HOLD_TICKS = 100, DELAY = 8;
	/** Pace delays (ticks): 0 = with you (haste), 1 = just behind (normal), 2 = half a second late (slow). */
	static final int[] PACE_DELAYS = {2, DELAY, 12};
	static final float SHARE = 0.4F;
	private static final Map<UUID, Integer> PACE = new HashMap<>();

	/** Cycles the shade's beat (0: fast, 1: normal, 2: slow) and returns the new mode. */
	public static int cyclePace(ServerPlayer player) {
		int next = (pace(player) + 1) % PACE_DELAYS.length;
		PACE.put(player.getUUID(), next);
		String key = switch (next) {
			case 0 -> "message.jaymospowers.darktide.mirror_fast";
			case 2 -> "message.jaymospowers.darktide.mirror_slow";
			default -> "message.jaymospowers.darktide.mirror_normal";
		};
		player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(key).withStyle(net.minecraft.ChatFormatting.DARK_AQUA));
		return next;
	}

	static int pace(ServerPlayer player) {
		return PACE.getOrDefault(player.getUUID(), 1);
	}
	// ================================================================================================================

	/** Since when each user's meter has stood high (game time). */
	private static final Map<UUID, Long> HIGH_SINCE = new HashMap<>();
	/** The shade's blows to come: whose, on whom, for how much, and when. */
	private record Echo(UUID owner, ServerLevel level, int foe, float damage, long at) {
	}

	private static final ArrayDeque<Echo> ECHOES = new ArrayDeque<>();
	/** While the shade's own blow lands: it isn't echoed again. */
	private static boolean echoing;

	private DarktideMirror() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DarktideMirror::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(DarktideMirror::afterDamage);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HIGH_SINCE.clear();
			ECHOES.clear();
		});
	}

	static void forget(ServerPlayer player) {
		HIGH_SINCE.remove(player.getUUID());
		PACE.remove(player.getUUID());
		player.removeAttached(DarktideState.MIRROR);
	}

	static boolean up(ServerPlayer player) {
		return Boolean.TRUE.equals(player.getAttached(DarktideState.MIRROR));
	}

	/** Where the shade stands beside {@code player}. */
	static Vec3 spot(ServerPlayer player) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		return player.position().add(right.scale(DarktideState.MIRROR_SIDE)).subtract(look.scale(DarktideState.MIRROR_BACK));
	}

	private static void afterDamage(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		if (echoing || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
			|| !source.is(DamageTypes.PLAYER_ATTACK) || entity == player || !up(player)) {
			return;
		}
		ECHOES.add(new Echo(player.getUUID(), player.level(), entity.getId(), taken * SHARE, player.level().getGameTime() + PACE_DELAYS[pace(player)]));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean can = DarktidePower.has(player) && DarktidePower.mastered(player) && player.isAlive() && !player.isSpectator();
				boolean emoting = up(player) && (Emotes.taunting(player, 0.0F) >= 0.0F || Emotes.waving(player, 0.0F) >= 0.0F
					|| Emotes.clapping(player, 0.0F) >= 0.0F || Emotes.whistling(player, 0.0F) >= 0.0F || Emotes.gestureTime(player, 0.0F) >= 0.0F);
				boolean high = can && (Flourish.tier(player) >= TIER || emoting);
				long now = player.level().getGameTime();
				if (!high) {
					HIGH_SINCE.remove(player.getUUID());
					if (up(player)) {
						sink(player);
					}
					continue;
				}
				long since = HIGH_SINCE.computeIfAbsent(player.getUUID(), id -> now);
				if (!up(player) && now - since >= HOLD_TICKS) {
					rise(player);
				}
			}
		}
		while (!ECHOES.isEmpty() && ECHOES.peekFirst().level.getGameTime() >= ECHOES.peekFirst().at) {
			strike(server, ECHOES.pollFirst());
		}
	}

	private static void rise(ServerPlayer player) {
		player.setAttached(DarktideState.MIRROR, true);
		ServerLevel level = player.level();
		Vec3 at = spot(player);
		DarktideLooks.pool(level, at, DarktideLooks.BODY_POOL, 24);
		DarktideLooks.ink(level, at.add(0.0, 0.8, 0.0), 16, 0.35);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.7F, 0.5F);
	}

	private static void sink(ServerPlayer player) {
		player.removeAttached(DarktideState.MIRROR);
		ServerLevel level = player.level();
		Vec3 at = spot(player);
		DarktideLooks.ink(level, at.add(0.0, 0.8, 0.0), 12, 0.35);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5F, 0.6F);
	}

	private static void strike(MinecraftServer server, Echo echo) {
		ServerPlayer player = server.getPlayerList().getPlayer(echo.owner);
		if (player == null || player.level() != echo.level || !up(player) || !(echo.level.getEntity(echo.foe) instanceof LivingEntity foe) || !foe.isAlive()) {
			return;
		}
		Vec3 from = spot(player).add(0.0, player.getBbHeight() * 0.6, 0.0);
		Vec3 at = foe.getBoundingBox().getCenter();
		echoing = true;
		try {
			DarktideMoves.hit(player, foe, echo.damage);
		} finally {
			echoing = false;
		}
		DarktideLooks.cut(echo.level, from, at, foe.getBbWidth() + 1.0, DarktideLooks.KNIFE_STROKE, DarktideLooks.MIRROR);
		echo.level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 0.7F);
	}
}
