package com.jaymospowers.power.zfighter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server half of the Scouter's Detective and Forensic modes (adapted from Batman by Yo Fadda, entered from the ] emote
 * wheel). Tracks each wearer's active mode and keeps a short-lived ring buffer of recent footprints, blood/combat sites,
 * and crime scenes per dimension so Forensic Mode can surface them on the wearer's screen.
 */
public final class ZFighterForensics {
	/** Scouter modes: standard readout, Detective Mode, Forensic Mode. */
	public static final int OFF = 0, DETECTIVE = 1, FORENSIC = 2;
	/** Forensic trace kinds: footprints, blood/combat strike, death/crime scene. */
	public static final int TRACE_FOOTPRINT = 0, TRACE_BLOOD = 1, TRACE_DEATH = 2;

	/** How long a trace stays readable (3 minutes), max traces kept per dimension, and max sent at once. */
	static final int LIFETIME_TICKS = 3600;
	static final int MAX_TRACES = 512;
	static final int MAX_SENT = 64;
	/** How far Forensic Mode reads traces, and how far from any player footprints are sampled. */
	static final double READ_RANGE = 32.0;
	static final double SAMPLE_RANGE = 48.0;
	/** Minimum distance an entity moves between footprints, and ticks between sampling / syncing. */
	static final double STEP_DIST_SQR = 1.8 * 1.8;
	static final int SAMPLE_EVERY = 10;
	static final int SYNC_EVERY = 10;

	private record StoredTrace(int kind, double x, double y, double z, float yaw, long atTick, String subject, String detail) {
	}

	private static final Map<UUID, Integer> MODES = new HashMap<>();
	private static final Map<ResourceKey<Level>, Deque<StoredTrace>> TRACES = new HashMap<>();
	private static final Map<UUID, Vec3> LAST_STEP = new HashMap<>();

	private ZFighterForensics() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0.5F || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			record(level, new StoredTrace(TRACE_BLOOD, entity.getX(), entity.getY() + 0.08, entity.getZ(), entity.getYRot(),
				level.getGameTime(), entity.getDisplayName().getString(), describeSource(source)));
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			record(level, new StoredTrace(TRACE_DEATH, entity.getX(), entity.getY() + 0.1, entity.getZ(), entity.getYRot(),
				level.getGameTime(), entity.getDisplayName().getString(), describeSource(source)));
			LAST_STEP.remove(entity.getUUID());
		});
		ServerTickEvents.END_LEVEL_TICK.register(ZFighterForensics::tickLevel);
	}

	/** Client chose a scouter mode from the ] wheel (or toggled it off). */
	static void setMode(ServerPlayer player, int mode) {
		int next = (mode == DETECTIVE || mode == FORENSIC) && ZFighterScouter.wearing(player) && !player.isSpectator() ? mode : OFF;
		if (next == OFF) {
			MODES.remove(player.getUUID());
			ZFighterSensesNet.send(player, new ZFighterSensesNet.ForensicTraces(List.of()));
		} else {
			MODES.put(player.getUUID(), next);
			if (next == FORENSIC) {
				syncTo(player, player.level());
			} else {
				ZFighterSensesNet.send(player, new ZFighterSensesNet.ForensicTraces(List.of()));
			}
		}
	}

	public static int mode(Player player) {
		return MODES.getOrDefault(player.getUUID(), OFF);
	}

	static void forget(UUID id) {
		MODES.remove(id);
		LAST_STEP.remove(id);
	}

	private static void tickLevel(ServerLevel level) {
		long now = level.getGameTime();
		Deque<StoredTrace> deque = TRACES.get(level.dimension());
		if (deque != null) {
			while (!deque.isEmpty() && now - deque.peekFirst().atTick > LIFETIME_TICKS) {
				deque.removeFirst();
			}
			if (deque.isEmpty()) {
				TRACES.remove(level.dimension());
			}
		}
		List<ServerPlayer> players = level.players();
		if (players.isEmpty()) {
			return;
		}
		if (now % SAMPLE_EVERY == 0) {
			sampleFootprints(level, players, now);
		}
		if (now % SYNC_EVERY == 0) {
			for (ServerPlayer player : players) {
				int current = MODES.getOrDefault(player.getUUID(), OFF);
				if (current == OFF) {
					continue;
				}
				if (!ZFighterScouter.wearing(player) || player.isSpectator()) {
					MODES.remove(player.getUUID());
					ZFighterSensesNet.send(player, new ZFighterSensesNet.ForensicTraces(List.of()));
					continue;
				}
				if (current == FORENSIC) {
					syncTo(player, level);
				}
			}
		}
	}

	private static void sampleFootprints(ServerLevel level, List<ServerPlayer> players, long now) {
		// only keep footprints near players so idle worlds stay cheap
		Map<UUID, LivingEntity> seen = new HashMap<>();
		for (ServerPlayer viewer : players) {
			if (viewer.isSpectator()) {
				continue;
			}
			AABB box = viewer.getBoundingBox().inflate(SAMPLE_RANGE);
			for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
				e -> e.isAlive() && !e.isSpectator() && e.onGround() && !e.isPassenger())) {
				seen.putIfAbsent(entity.getUUID(), entity);
			}
		}
		for (LivingEntity entity : seen.values()) {
			Vec3 pos = entity.position();
			Vec3 prev = LAST_STEP.get(entity.getUUID());
			if (prev != null && prev.distanceToSqr(pos) < STEP_DIST_SQR) {
				continue;
			}
			LAST_STEP.put(entity.getUUID(), pos);
			if (prev == null) {
				continue;
			}
			float yaw = (float)(Math.toDegrees(Math.atan2(pos.z - prev.z, pos.x - prev.x)) - 90.0);
			record(level, new StoredTrace(TRACE_FOOTPRINT, pos.x, pos.y + 0.04, pos.z, yaw, now,
				entity.getDisplayName().getString(), kindLabel(entity)));
		}
		if (LAST_STEP.size() > 512) {
			LAST_STEP.keySet().retainAll(seen.keySet());
		}
	}

	private static void syncTo(ServerPlayer player, ServerLevel level) {
		Deque<StoredTrace> deque = TRACES.get(level.dimension());
		if (deque == null || deque.isEmpty()) {
			ZFighterSensesNet.send(player, new ZFighterSensesNet.ForensicTraces(List.of()));
			return;
		}
		long now = level.getGameTime();
		double maxSqr = READ_RANGE * READ_RANGE;
		List<StoredTrace> near = new ArrayList<>();
		for (StoredTrace trace : deque) {
			if (now - trace.atTick > LIFETIME_TICKS) {
				continue;
			}
			double dx = trace.x - player.getX();
			double dy = trace.y - player.getY();
			double dz = trace.z - player.getZ();
			if (dx * dx + dy * dy + dz * dz <= maxSqr) {
				near.add(trace);
			}
		}
		// keep blood and death clues first, then nearest footprints
		near.sort(Comparator.<StoredTrace>comparingInt(t -> t.kind == TRACE_FOOTPRINT ? 1 : 0)
			.thenComparingDouble(t -> {
				double dx = t.x - player.getX();
				double dy = t.y - player.getY();
				double dz = t.z - player.getZ();
				return dx * dx + dy * dy + dz * dz;
			}));
		int count = Math.min(near.size(), MAX_SENT);
		List<ZFighterSensesNet.ForensicTrace> out = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			StoredTrace t = near.get(i);
			int ageSeconds = (int)Math.max(0L, (now - t.atTick) / 20L);
			out.add(new ZFighterSensesNet.ForensicTrace(t.kind, t.x, t.y, t.z, t.yaw, ageSeconds, t.subject, t.detail));
		}
		ZFighterSensesNet.send(player, new ZFighterSensesNet.ForensicTraces(out));
	}

	private static void record(ServerLevel level, StoredTrace trace) {
		Deque<StoredTrace> deque = TRACES.computeIfAbsent(level.dimension(), ignored -> new ArrayDeque<>());
		if (deque.size() >= MAX_TRACES) {
			deque.removeFirst();
		}
		deque.addLast(trace);
	}

	private static String kindLabel(LivingEntity entity) {
		if (entity instanceof Player) {
			return "Fighter";
		}
		if (entity instanceof Enemy) {
			return "Foe";
		}
		if (entity instanceof Animal) {
			return "Beast";
		}
		return "Folk";
	}

	private static String describeSource(DamageSource source) {
		Entity attacker = source.getEntity();
		if (attacker instanceof LivingEntity living) {
			String name = living.getDisplayName().getString();
			ItemStack weapon = living.getMainHandItem();
			if (!weapon.isEmpty()) {
				return name + " (" + weapon.getHoverName().getString() + ")";
			}
			return name;
		}
		if (attacker != null) {
			return attacker.getDisplayName().getString();
		}
		return source.getMsgId();
	}
}
