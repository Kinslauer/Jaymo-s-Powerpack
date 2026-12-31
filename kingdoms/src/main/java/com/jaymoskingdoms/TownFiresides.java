package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Grounded;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Town campfire gatherings: brings barbarian {@link Firesides} poses and idle fireside warmth to regular townsfolk
 * around any lit campfire in a settlement (alongside {@link CampfireWard}). Reuses {@link Firesides#POSE} and
 * {@link GroundSeats} so townsfolk warm their hands, lean back, hunch, chat and cheer up around the flames.
 */
public final class TownFiresides {
	static final int EVERY = 20;
	static final double WATCHED = 64.0;
	static final int SEARCH_RADIUS = 32;
	static final int SEARCH_Y = 8;
	static final int MAX_SITTERS = 6;
	static final double SIT_MIN = 1.8, SIT_MAX = 3.8;
	static final int STAY_MIN = 800, STAY_MORE = 1000;
	static final long RESCAN_TICKS = 200L;

	private static final int[] TOWN_POSES = {Firesides.WARM, Firesides.LEAN, Firesides.HUNCH, Firesides.SING};

	private static final class Sitter {
		final BlockPos fire;
		final BlockPos spot;
		final long until;
		int pose;
		boolean cheered;
		boolean logged;

		Sitter(BlockPos fire, BlockPos spot, long until, int pose) {
			this.fire = fire;
			this.spot = spot;
			this.until = until;
			this.pose = pose;
		}
	}

	private record FireCache(@Nullable BlockPos pos, long scannedAt) {
	}

	private static final Map<Integer, FireCache> TOWN_FIRES = new HashMap<>();
	private static final Map<Villager, Sitter> SITTERS = new IdentityHashMap<>();

	private TownFiresides() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownFiresides::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TOWN_FIRES.clear();
			SITTERS.clear();
		});
	}

	public static boolean sitting(LivingEntity entity) {
		return entity instanceof Villager v && SITTERS.containsKey(v);
	}

	/** Finds a lit campfire in {@code f}, cached briefly to avoid repeated block scans. */
	static @Nullable BlockPos nearestFire(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		FireCache cache = TOWN_FIRES.get(f.id());
		if (cache != null && now - cache.scannedAt() < RESCAN_TICKS) {
			if (cache.pos() != null && Loaded.made(level, cache.pos()) && isLitFire(level, cache.pos())) {
				return cache.pos();
			}
			if (cache.pos() == null) {
				return null;
			}
		}
		BlockPos seat = f.seat();
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(
			seat.offset(-SEARCH_RADIUS, -SEARCH_Y, -SEARCH_RADIUS),
			seat.offset(SEARCH_RADIUS, SEARCH_Y, SEARCH_RADIUS))) {
			if (!Loaded.made(level, pos)) {
				continue;
			}
			// (on the town's ground: a chimney's fire on a roof isn't one to gather round, Grounded)
			if (isLitFire(level, pos) && Grounded.groundFire(level, pos)) {
				double d = pos.distSqr(seat);
				if (d < bestDist) {
					bestDist = d;
					best = pos.immutable();
				}
			}
		}
		TOWN_FIRES.put(f.id(), new FireCache(best, now));
		return best;
	}

	/** {@code f} has a new fire: sought again next time. */
	static void lookAgain(Faction f) {
		TOWN_FIRES.remove(f.id());
	}

	private static boolean isLitFire(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(state);
	}

	private static boolean watched(ServerLevel level, BlockPos pos) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(pos, WATCHED)) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		long timeOfDay = Royals.timeOfDay(level);
		boolean bedtime = timeOfDay >= Homes.BEDTIME || timeOfDay < 500L;
		boolean cozyTime = (timeOfDay >= 10200L && timeOfDay < Homes.BEDTIME) || level.isRaining();

		// Update active sitters
		for (Villager v : new ArrayList<>(SITTERS.keySet())) {
			Sitter s = SITTERS.get(v);
			if (s == null) {
				continue;
			}
			if (!v.isRemoved() && (SitDownTalks.busy(v) || SharedPot.busy(v))) {
				// (talking across the fire, or eating what was cooked on it: they stay till that's done)
				continue;
			}
			if (!v.isAlive() || v.isRemoved() || bedtime || now >= s.until || Meals.eating(v) || Meals.due(v, timeOfDay) || SitDownTalks.unfit(v)
				|| McaCompat.panicking(v) || v.getTradingPlayer() != null || !Loaded.made(level, s.fire) || !isLitFire(level, s.fire)) {
				release(v);
				continue;
			}
			Vec3 fireCenter = Vec3.atCenterOf(s.fire);
			double dist = Math.hypot(v.getX() - fireCenter.x, v.getZ() - fireCenter.z);
			if (!GroundSeats.sitting(v)) {
				if (dist <= SIT_MAX && dist >= 1.2) {
					if (GroundSeats.sitDown(v, fireCenter)) {
						v.setAttached(Firesides.POSE, s.pose);
					}
				} else if (v.getNavigation().isDone()) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, s.spot, 0.5F, 1);
				}
			} else {
				v.getLookControl().setLookAt(fireCenter.x, fireCenter.y + 0.4, fireCenter.z);
				RandomSource rng = level.getRandom();
				if (rng.nextFloat() < 0.04F) {
					s.pose = TOWN_POSES[rng.nextInt(TOWN_POSES.length)];
					v.setAttached(Firesides.POSE, s.pose);
				}
				if (!s.cheered && rng.nextFloat() < 0.05F) {
					s.cheered = true;
					McaCompat.cheer(v, 1);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 1.8, v.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
					ThoughtBubbles.show(level, v, ThoughtBubbles.HAPPY);
					if (!s.logged) {
						s.logged = true;
						VillagerDiary.record(level, v, "campfire", "");
					}
				}
				if (rng.nextFloat() < 0.02F) {
					level.playSound(null, s.fire, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.4F, 1.0F);
					ThoughtBubbles.show(level, v, ThoughtBubbles.CHATTING);
				}
			}
		}

		if (bedtime) {
			return;
		}

		// Invite idle townsfolk to gather around lit town campfires
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Loaded.made(level, f.seat()) || !watched(level, f.seat())) {
				continue;
			}
			BlockPos fire = nearestFire(level, f);
			if (fire == null) {
				continue;
			}
			int current = 0;
			for (Sitter s : SITTERS.values()) {
				if (s.fire.equals(fire)) {
					current++;
				}
			}
			if (current >= MAX_SITTERS) {
				continue;
			}
			AABB box = new AABB(fire).inflate(26.0);
			List<Villager> candidates = level.getEntitiesOfClass(Villager.class, box,
				v -> v.isAlive() && !v.isBaby() && !Visitors.is(v) && !SITTERS.containsKey(v)
					&& !Meals.eating(v) && !Overheard.inScene(v) && !McaCompat.panicking(v)
					&& !Bards.dancing(v) && !Bards.holdsLute(v) && v.getTradingPlayer() == null
					&& Routines.free(v, timeOfDay) && !Routines.busy(v) && !Meals.due(v, timeOfDay) && !SeatLife.full(v));
			RandomSource rng = level.getRandom();
			for (Villager v : candidates) {
				if (current >= MAX_SITTERS) {
					break;
				}
				boolean wantsFire = EveningRoutines.planOf(v) == EveningRoutines.Plan.CAMPFIRE;
				float chance = wantsFire ? 0.35F : cozyTime ? 0.06F : 0.015F;
				if (rng.nextFloat() >= chance) {
					continue;
				}
				if (join(level, v, fire)) {
					current++;
				}
			}
		}
	}

	/** {@code v} goes to sit on the ground by {@code fire} a while; false if there's no room there. */
	static boolean join(ServerLevel level, Villager v, BlockPos fire) {
		if (SITTERS.containsKey(v) || SITTERS.values().stream().filter(s -> s.fire.equals(fire)).count() >= MAX_SITTERS) {
			return false;
		}
		RandomSource rng = level.getRandom();
		BlockPos spot = pickSpot(level, fire, rng);
		if (spot == null) {
			return false;
		}
		SITTERS.put(v, new Sitter(fire, spot, level.getGameTime() + STAY_MIN + rng.nextInt(STAY_MORE), TOWN_POSES[rng.nextInt(TOWN_POSES.length)]));
		Courses.fresh(v);
		BehaviorUtils.setWalkAndLookTargetMemories(v, spot, 0.5F, 1);
		return true;
	}

	private static @Nullable BlockPos pickSpot(ServerLevel level, BlockPos fire, RandomSource rng) {
		for (int i = 0; i < 8; i++) {
			double angle = rng.nextDouble() * Math.PI * 2.0;
			double dist = SIT_MIN + rng.nextDouble() * (SIT_MAX - SIT_MIN);
			BlockPos raw = fire.offset((int) Math.round(Math.cos(angle) * dist), 0, (int) Math.round(Math.sin(angle) * dist));
			if (!Loaded.made(level, raw)) {
				continue;
			}
			BlockPos stand = Construction.standable(level, raw, 2);
			if (Math.abs(stand.getY() - fire.getY()) <= 1 && stand.distSqr(fire) >= 3) {
				return stand;
			}
		}
		return null;
	}

	static void release(Villager v) {
		SITTERS.remove(v);
		if (GroundSeats.sitting(v)) {
			GroundSeats.standUp(v);
		}
		v.removeAttached(Firesides.POSE);
	}
}
