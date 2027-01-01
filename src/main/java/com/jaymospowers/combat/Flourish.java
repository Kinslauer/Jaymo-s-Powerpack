package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.Swing;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.darktide.DarktidePower;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Invisible style meter for Pocket Arsenal and Darktide: climbs as you vary moves and weapons, falls when you repeat
 * yourself or get hit, and feeds power abilities (Darktide's Mirror Shade, Arsenal's Rift Overdrive and Quadruple S).
 * No HUD chip is shown; clients draw a faint, subtle aura (inky shadow for Darktide, ender/void glow for Arsenal).
 */
public final class Flourish {
	public static final int TIER_POINTS = 100, TIERS = 5, MAX = TIER_POINTS * TIERS;
	public static final int TOP_THRESHOLD = 450; // 90%
	static final int BASE = 6, PER_KIND = 4, RECENT = 6, REPEAT_DRAIN = 8;
	static final float AIR_SHARE = 0.5F;
	static final float HURT_AT = 1.0F;
	static final int IDLE_TICKS = 100, EBB = 5;

	/** The meter's points (0 to {@link #MAX}), synced to all nearby clients so they can draw the faint aura. */
	public static final AttachmentType<Integer> POINTS = AttachmentRegistry.create(JaymosPowers.id("flourish"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final class State {
		final ArrayDeque<String> recent = new ArrayDeque<>();
		long lastGain;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private Flourish() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F) {
				return;
			}
			if (source.getEntity() instanceof ServerPlayer player && entity != player && eligible(player)) {
				landed(player, entity, source);
			}
			if (entity instanceof ServerPlayer hurt && taken >= HURT_AT && source.getEntity() != hurt && eligible(hurt)) {
				struck(hurt);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Flourish::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** Only Arsenal and Darktide carry the invisible style meter. */
	public static boolean eligible(Player player) {
		return Powers.has(player, ArsenalPower.INSTANCE) || DarktidePower.has(player);
	}

	/** {@code player}'s points (0 to {@link #MAX}). */
	public static int points(Player player) {
		Integer points = player.getAttached(POINTS);
		return points == null ? 0 : points;
	}

	/** {@code player}'s tier, 0 (none) to {@link #TIERS}. */
	public static int tier(Player player) {
		return Math.min(TIERS, points(player) / TIER_POINTS);
	}

	/** Normalized 0..1 level for aura intensity. */
	public static float ratio(Player player) {
		return Math.min(1.0F, points(player) / (float) MAX);
	}

	/** Whether {@code player} is at or above 90% ({@link #TOP_THRESHOLD}). */
	public static boolean atPeak(Player player) {
		return points(player) >= TOP_THRESHOLD;
	}

	/** Adds {@code amount} (or takes it, negative) to {@code player}'s meter. */
	public static void add(ServerPlayer player, int amount) {
		if (!eligible(player)) {
			if (player.hasAttached(POINTS)) {
				player.removeAttached(POINTS);
			}
			return;
		}
		int was = points(player);
		int now = Math.max(0, Math.min(MAX, was + amount));
		if (now != was) {
			if (now == 0) {
				player.removeAttached(POINTS);
			} else {
				player.setAttached(POINTS, now);
			}
		}
		if (amount > 0) {
			STATES.computeIfAbsent(player.getUUID(), id -> new State()).lastGain = player.level().getGameTime();
		}
	}

	/** Spends {@code amount} from {@code player}'s meter if they have at least that much. */
	public static boolean spend(ServerPlayer player, int amount) {
		if (points(player) < amount) {
			return false;
		}
		add(player, -amount);
		return true;
	}

	/** Records a named move (e.g. a parry, taunt, or power ability) into variety and awards points. */
	public static void note(ServerPlayer player, String kind, int bonus) {
		MoveView.noted(player, kind);
		if (!eligible(player)) {
			return;
		}
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		int repeat = countTrailing(state.recent, kind);
		pushRecent(state.recent, kind);
		if (repeat >= 2) {
			add(player, -REPEAT_DRAIN);
			return;
		}
		Set<String> distinct = new HashSet<>(state.recent);
		add(player, bonus + PER_KIND * distinct.size());
	}

	private static void landed(ServerPlayer player, LivingEntity target, DamageSource source) {
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		String kind = kind(player, source);
		int repeat = countTrailing(state.recent, kind);
		pushRecent(state.recent, kind);
		if (repeat >= 2) {
			add(player, -REPEAT_DRAIN);
			return;
		}
		Set<String> distinct = new HashSet<>(state.recent);
		float gain = BASE + PER_KIND * distinct.size();
		if (!target.onGround()) {
			gain *= 1.0F + AIR_SHARE;
		}
		add(player, Math.round(gain));
	}

	private static void struck(ServerPlayer player) {
		int pts = points(player);
		if (pts <= 0) {
			return;
		}
		int currentTier = Math.min(TIERS, pts / TIER_POINTS);
		int target = Math.max(0, (currentTier - 1) * TIER_POINTS);
		add(player, target - pts);
	}

	private static int countTrailing(ArrayDeque<String> recent, String kind) {
		int count = 0;
		var it = recent.descendingIterator();
		while (it.hasNext() && it.next().equals(kind)) {
			count++;
		}
		return count;
	}

	private static void pushRecent(ArrayDeque<String> recent, String kind) {
		recent.addLast(kind);
		while (recent.size() > RECENT) {
			recent.removeFirst();
		}
	}

	static String kind(ServerPlayer player, DamageSource source) {
		if (source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK)) {
			String item = BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
			return "blow:" + item + "#" + Swing.beat(player) + (player.onGround() ? "" : "^");
		}
		if (source.getDirectEntity() != null && source.getDirectEntity() != player) {
			return "shot:" + BuiltInRegistries.ENTITY_TYPE.getKey(source.getDirectEntity().getType());
		}
		return "art:" + source.typeHolder().getRegisteredName();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!eligible(player)) {
				if (player.hasAttached(POINTS)) {
					player.removeAttached(POINTS);
				}
				continue;
			}
			int pts = points(player);
			if (pts <= 0) {
				continue;
			}
			long now = player.level().getGameTime();
			State state = STATES.get(player.getUUID());
			if (!player.isAlive() || player.isSpectator()) {
				player.removeAttached(POINTS);
				continue;
			}
			if (state == null || now - state.lastGain >= IDLE_TICKS) {
				add(player, -EBB);
			}
			int tier = tier(player);
			if (tier > 0) {
				Power power = Powers.of(player);
				if (power != null) {
					power.flourish(player, tier);
				}
			}
		}
	}
}
