package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

/**
 * A villager whose job block or bed it can't walk to lets it go and takes another (Andy's picks, 2026-12-02: in Epic
 * towns a fifth to two fifths of the job blocks, and up to a third of the beds, stand where no path reaches). Every so
 * often each villager near a player, once near enough its job block or bed to find a path there, looks for one: none, and
 * the claim is given up ({@link Villager#releasePoi}; an MCA villager's bed through MCA, which finds it another,
 * {@link McaCompat#leaveHome}). That spot is remembered against the villager for a day, so if it claims it straight back
 * it lets it go again at once rather than walking at it.
 */
public final class ReachCheck {
	/** How often (ticks) the villagers round players are gone over; each villager is looked at about this often. */
	static final int EVERY = 20, EACH = 600;
	/** Paths worked out at most in one go (they cost). */
	static final int PATHS_PER_GO = 4;
	/** Villagers this near a player are looked at; a claim is tried only from this near it (farther, the path search gives up first). */
	static final double AROUND = 48.0, NEAR_ENOUGH = 20.0;
	/** A spot let go is not tried again by the same villager for a day. */
	static final long FORGET = 24000L;

	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final Map<UUID, Map<Long, Long>> GIVEN_UP = new HashMap<>();

	private ReachCheck() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ReachCheck::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NEXT.clear();
			GIVEN_UP.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		int paths = PATHS_PER_GO;
		for (ServerLevel level : server.getAllLevels()) {
			long now = level.getGameTime();
			for (ServerPlayer player : level.players()) {
				for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(AROUND), Villager::isAlive)) {
					if (paths <= 0) {
						return;
					}
					if (NEXT.getOrDefault(v.getUUID(), 0L) > now || v.isPassenger() || v.isSleeping()) {
						continue;
					}
					NEXT.put(v.getUUID(), now + EACH + v.getRandom().nextInt(EACH / 3));
					paths -= check(level, v, MemoryModuleType.JOB_SITE, now);
					paths -= check(level, v, MemoryModuleType.HOME, now);
				}
			}
		}
		if (NEXT.size() > 4096) {
			long now = server.overworld().getGameTime();
			NEXT.values().removeIf(t -> t < now);
			GIVEN_UP.values().forEach(m -> m.values().removeIf(t -> t < now));
			GIVEN_UP.values().removeIf(Map::isEmpty);
		}
	}

	/** Checks {@code v}'s claim in {@code memory}; how many paths that cost (0 or 1). */
	private static int check(ServerLevel level, Villager v, MemoryModuleType<GlobalPos> memory, long now) {
		Optional<GlobalPos> claim = v.getBrain().getMemoryInternal(memory);
		if (claim == null || claim.isEmpty() || claim.get().dimension() != level.dimension()) {
			return 0;
		}
		BlockPos at = claim.get().pos();
		Map<Long, Long> gaveUp = GIVEN_UP.get(v.getUUID());
		if (gaveUp != null && gaveUp.getOrDefault(at.asLong(), 0L) > now) {
			letGo(v, memory);
			return 0;
		}
		if (!Loaded.made(level, at) || v.blockPosition().distSqr(at) > NEAR_ENOUGH * NEAR_ENOUGH) {
			return 0;
		}
		Path path = v.getNavigation().createPath(at, 1);
		if (path != null && path.canReach()) {
			return 1;
		}
		letGo(v, memory);
		GIVEN_UP.computeIfAbsent(v.getUUID(), k -> new HashMap<>()).put(at.asLong(), now + FORGET);
		return 1;
	}

	private static void letGo(Villager v, MemoryModuleType<GlobalPos> memory) {
		if (memory == MemoryModuleType.HOME && McaCompat.isMca(v)) {
			McaCompat.leaveHome(v);
			return;
		}
		v.releasePoi(memory);
		v.getBrain().eraseMemory(memory);
	}
}
