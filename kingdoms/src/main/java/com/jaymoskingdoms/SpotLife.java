package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Townsfolk at leisure indoors (Dege, 2026-12-13: "too often i see groups on the roof of a building when they could be
 * filling the entire city's various interiors"). Of an evening, and whenever rain or snow is falling on them in their free
 * hours, a grown villager with nothing else to do now and then goes in and takes a free seat or a place by an indoor fire
 * ({@link Spots}: a tavern's stools, a table's, a hearth's) and sits there a while, one to a seat. They get up when
 * something needs them (a fight, a hurt, a talk, their bed). Work spots are kept by the trades' own code
 * ({@link WorkScenes}, {@link Meals}), which now looks for them too.
 */
public final class SpotLife {
	static final int EVERY = 20;
	/** Villagers this near a player are minded; a spot is looked for this far round them. */
	static final double AROUND = 40.0, REACH = 24.0;
	/** One think in this many, someone free of an evening goes in (one in {@link #WET_CHANCE} with rain on them). */
	static final int CHANCE = 5, WET_CHANCE = 2;
	/** How long they stay (ticks, least and more); a walk that hasn't got there by now is given up. */
	static final int STAY_MIN = 1200, STAY_MORE = 1800;
	static final long WALK_TICKS = 600L;
	/** At the spot within this (blocks). */
	static final double AT = 1.3;

	private record Doing(Spots.Placed spot, long until, long started) {
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();

	private SpotLife() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpotLife::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DOING.clear());
	}

	/** {@code v} is at (or on the way to) a seat or a hearth of ours. */
	public static boolean busy(Villager v) {
		return DOING.containsKey(v.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long t = Royals.timeOfDay(level);
		long now = level.getGameTime();
		Set<UUID> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(AROUND), Villager::isAlive)) {
				if (!seen.add(v.getUUID())) {
					continue;
				}
				Doing d = DOING.get(v.getUUID());
				if (d != null) {
					carryOn(level, v, d, t, now);
				} else {
					begin(level, v, t, now);
				}
			}
		}
		DOING.entrySet().removeIf(e -> now - e.getValue().started() > STAY_MIN + STAY_MORE + WALK_TICKS + 200L);
	}

	private static void begin(ServerLevel level, Villager v, long t, long now) {
		if (v.isBaby() || t >= Routines.NIGHT || !Routines.freeOf(v, t) || Routines.busy(v) || Festivals.going(v) || v.getTradingPlayer() != null
			|| CourtLife.courtier(v)) {
			return;
		}
		boolean wet = DayPlans.wet(level, v.blockPosition());
		boolean evening = t >= Routines.EVENING;
		if (!wet && SeatLife.full(v)) {
			// (as many of the town sitting about as should: out of the rain, anyone may)
			return;
		}
		if (!wet && !evening || v.getRandom().nextInt(wet ? WET_CHANCE : CHANCE) != 0) {
			return;
		}
		List<Spots.Placed> near = Spots.near(level, v.blockPosition(), REACH);
		Spots.Placed spot = Spots.take(level, v.getUUID(), v.blockPosition(), near, Spots.LEISURE::contains);
		if (spot == null) {
			return;
		}
		long stay = STAY_MIN + v.getRandom().nextInt(STAY_MORE);
		DOING.put(v.getUUID(), new Doing(spot, Math.min(Routines.NIGHT, t + stay), now));
		BehaviorUtils.setWalkAndLookTargetMemories(v, spot.pos(), 0.5F, 0);
	}

	private static void carryOn(ServerLevel level, Villager v, Doing d, long t, long now) {
		BlockPos at = d.spot().pos();
		boolean far = v.position().distanceToSqr(Vec3.atBottomCenterOf(at)) > AT * AT;
		boolean over = t >= d.until() || t < Routines.WORK_FROM || v.getTarget() != null || v.hurtTime > 0 || v.isSleeping()
			|| Approaches.talking(v) || McaCompat.panicking(v) || Frights.afraid(v.getUUID()) || !Loaded.made(level, at)
			|| far && now - d.started() > WALK_TICKS || far && v.isPassenger();
		if (over) {
			stop(v, d);
			return;
		}
		Spots.hold(at, v.getUUID(), now);
		if (far) {
			if (v.getNavigation().isDone()) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, at, 0.5F, 0);
			}
			return;
		}
		if (!v.isPassenger()) {
			v.getNavigation().stop();
			GroundSeats.sitDown(v, face(d.spot()));
		}
	}

	/** What one at {@code spot} looks at: the table or the fire it faces. */
	private static @Nullable Vec3 face(Spots.Placed spot) {
		Direction facing = spot.facing();
		return facing == null ? null : Vec3.atBottomCenterOf(spot.pos().relative(facing));
	}

	private static void stop(Villager v, Doing d) {
		DOING.remove(v.getUUID());
		Spots.let(d.spot().pos(), v.getUUID());
		GroundSeats.standUp(v);
	}
}
