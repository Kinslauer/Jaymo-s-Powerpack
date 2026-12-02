package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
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
 * The Flourish meter (stylish combat patch 2, docs/StylishCombat-Plan.md; Andy picked "Flourish meter: a corner meter
 * that climbs as you vary moves and weapons, falls when you repeat yourself or get hit"). Everyone has one; it shows
 * only while it holds anything ({@code client.hud.FlourishHud}).
 * <ul>
 * <li><b>Filling:</b> each blow that lands is a kind of move ({@link #kind}: the weapon and the blow of the string it was,
 * a shot, or a power's move by its harm). It's worth {@link #BASE} and {@link #PER_KIND} for every different kind among
 * the last {@link #RECENT} ({@link #AIR_SHARE} more against a foe in the air). The same kind three times running is worth
 * nothing and drains {@link #REPEAT_DRAIN}. A taunt ({@code combat.Taunt}) fills it too.</li>
 * <li><b>Falling:</b> a hit taken of at least {@link #HURT_AT} drops it to the start of the tier below; nothing landed for
 * {@link #IDLE_TICKS}, it ebbs {@link #EBB} a second.</li>
 * <li><b>Tiers</b>, every {@link #TIER_POINTS}: Keen, Bold, Fierce, Peerless, Legendary (lang
 * {@code jaymospowers.flourish.tier.N}).</li>
 * <li><b>What it gives</b> (Darktide and Arsenal only): Darktide gains {@link #DARKTIDE_FLOW} Flow a second a tier;
 * Arsenal's cooldowns run {@link #ARSENAL_HASTE} ticks faster a second a tier. Darktide's mirror shade (patch 5) comes at
 * the top tiers.</li>
 * </ul>
 */
public final class Flourish {
	public static final int TIER_POINTS = 100, TIERS = 5, MAX = TIER_POINTS * TIERS;
	static final int BASE = 3, PER_KIND = 3, RECENT = 6, REPEAT_DRAIN = 8;
	static final float AIR_SHARE = 0.5F;
	static final float HURT_AT = 1.0F;
	static final int IDLE_TICKS = 100, EBB = 5;
	static final float DARKTIDE_FLOW = 0.6F;
	static final int ARSENAL_HASTE = 2;

	/** The meter's points (0 to {@link #MAX}), synced to its owner for the HUD. */
	public static final AttachmentType<Integer> POINTS = AttachmentRegistry.create(JaymosPowers.id("flourish"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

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
			if (source.getEntity() instanceof ServerPlayer player && entity != player) {
				landed(player, entity, source);
			}
			if (entity instanceof ServerPlayer hurt && taken >= HURT_AT && source.getEntity() != hurt) {
				struck(hurt);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Flourish::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			STATES.remove(handler.player.getUUID());
			Taunt.forget(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** {@code player}'s points (either side; the client knows only its own). */
	public static int points(Player player) {
		Integer points = player.getAttached(POINTS);
		return points == null ? 0 : points;
	}

	/** {@code player}'s tier, 0 (none) to {@link #TIERS}. */
	public static int tier(Player player) {
		return Math.min(TIERS, points(player) / TIER_POINTS);
	}

	/** Adds {@code amount} (or takes it, negative) to {@code player}'s meter. */
	public static void add(ServerPlayer player, int amount) {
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

	/** What kind of move {@code source} was, for the meter's variety. */
	static String kind(ServerPlayer player, DamageSource source) {
		if (source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK)) {
			String item = BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
			return "blow:" + item + "#" + com.jaymospowers.compat.ComboClashCompat.blowNumber(player) + (player.onGround() ? "" : "^");
		}
		if (source.getDirectEntity() != null && source.getDirectEntity() != player) {
			return "shot:" + BuiltInRegistries.ENTITY_TYPE.getKey(source.getDirectEntity().getType());
		}
		return "move:" + source.typeHolder().getRegisteredName();
	}

	private static void landed(ServerPlayer player, LivingEntity target, DamageSource source) {
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		String kind = kind(player, source);
		int repeats = 0;
		for (var it = state.recent.descendingIterator(); it.hasNext() && it.next().equals(kind);) {
			repeats++;
		}
		state.recent.addLast(kind);
		while (state.recent.size() > RECENT) {
			state.recent.removeFirst();
		}
		if (repeats >= 2) {
			add(player, -REPEAT_DRAIN);
			return;
		}
		Set<String> kinds = new HashSet<>(state.recent);
		float gain = BASE + PER_KIND * kinds.size();
		if (!target.onGround() && !target.isInWater()) {
			gain *= 1.0F + AIR_SHARE;
		}
		add(player, Math.round(gain));
	}

	/** {@code player} was hit: down to the start of the tier below. */
	private static void struck(ServerPlayer player) {
		int tier = tier(player);
		int floor = Math.max(0, (tier - 1) * TIER_POINTS);
		if (points(player) > floor) {
			add(player, floor - points(player));
		}
	}

	private static void tick(MinecraftServer server) {
		boolean second = server.getTickCount() % 20 == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int points = points(player);
			if (points <= 0) {
				continue;
			}
			long now = player.level().getGameTime();
			State state = STATES.get(player.getUUID());
			if ((state == null || now - state.lastGain > IDLE_TICKS) && server.getTickCount() % (20 / EBB) == 0) {
				add(player, -1);
			}
			if (!second || !player.isAlive()) {
				continue;
			}
			int tier = tier(player);
			Power power = Powers.of(player);
			if (tier > 0 && power == DarktidePower.INSTANCE) {
				DarktidePower.addFlowFrom(player, DARKTIDE_FLOW * tier);
			} else if (tier > 0 && power == ArsenalPower.INSTANCE) {
				ArsenalPower.hasten(player, ARSENAL_HASTE * tier);
			}
		}
	}
}
