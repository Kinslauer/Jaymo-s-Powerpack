package com.jaymospowers.combat;

import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a staggered mob does when it breaks ({@link Stagger.Way}): it runs. While it runs its own mind is held (the goals,
 * the targets, a brain's plans: {@code StaggerFlightAiMixin}) and it is steered from here; nobody is its target.
 * <ul>
 * <li><b>To heal</b> ({@link Stagger.Way#HEAL}): it runs {@link #RUN_AWAY} blocks from whoever hit it, then hunkers down
 * (a humanoid crouches) and mends, {@link #MEND_SHARE} of its health every second, until it is back past
 * {@link #HEALED_SHARE} or {@link #REST_MOST} ticks have gone. If its attacker comes after it (within {@link #FOUND}, in
 * sight) it runs again, up to {@link #RUNS} times; caught up with while it runs ({@link #CORNERED}), it turns and fights.</li>
 * <li><b>To die alone</b> ({@link Stagger.Way#HOLE}): it limps off, hunched, at {@link #HOLE_SPEED}, to the darkest, most
 * shut-in spot it can find within {@link #HOLE_RANGE} blocks away from the fight ({@link #hole}: walls, a roof, leaves,
 * shadow), and lies up there bleeding ({@link #BLEED_SHARE} of its health every {@link #BLEED_EVERY} ticks, credited to
 * whoever staggered it). Whatever can go down goes down there, and after {@link #DOWN_LAST} ticks down it dies (Downed's
 * own way out, {@link Downed#letDie}); anything else bleeds to death.</li>
 * </ul>
 * Not saved: a mob that is unloaded while it runs forgets it.
 */
public final class StaggerFlight {
	/** How far it runs to heal (blocks), and how fast (times its speed). */
	public static final int RUN_AWAY = 16;
	public static final double RUN_SPEED = 1.35, HOLE_SPEED = 0.7;
	/** The most it runs before stopping where it is (ticks). */
	public static final int RUN_MOST = 400;
	/** Its attacker this near while it runs to heal, after {@link #CORNER_AFTER} ticks of running: it turns and fights. */
	public static final double CORNERED = 2.5;
	public static final int CORNER_AFTER = 60;
	/** Healing: the share of its most health it mends each second, the share it rests until, and the most it rests (ticks). */
	public static final float MEND_SHARE = 0.04F, HEALED_SHARE = 0.8F;
	public static final int REST_MOST = 600;
	/** Found while it rests (its attacker this near and in sight): it runs again, up to this many runs in all. */
	public static final double FOUND = 8.0;
	public static final int RUNS = 3;
	/** How far it looks for a hole to die in (blocks), and how many spots it tries. */
	public static final int HOLE_RANGE = 20, HOLE_TRIES = 96;
	/** Dying in its hole: how often it bleeds (ticks), and what share of its most health each time. */
	public static final int BLEED_EVERY = 40;
	public static final float BLEED_SHARE = 0.03F;
	/** How long it lies down in its hole before it dies there (ticks). */
	public static final int DOWN_LAST = 600;

	private static final int RUN = 0, REST = 1;

	private static final class Flight {
		final @Nullable UUID from;
		boolean hole;
		@Nullable BlockPos to;
		int phase = RUN;
		long since;
		int runs = 1;
		int misses;
		long downSince = -1L;

		Flight(@Nullable UUID from, boolean hole, long now) {
			this.from = from;
			this.hole = hole;
			this.since = now;
		}
	}

	private static final Map<Mob, Flight> FLIGHTS = new WeakHashMap<>();

	private StaggerFlight() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(StaggerFlight::tick);
	}

	/** Whether {@code mob} is running from a stagger (to heal or to die). */
	public static boolean fleeing(Mob mob) {
		return FLIGHTS.containsKey(mob);
	}

	/** Whether {@code mob}'s own mind is held for its flight this tick (it's steered by {@link #steer} instead). */
	public static boolean drives(Mob mob) {
		return !FLIGHTS.isEmpty() && FLIGHTS.containsKey(mob) && mob.isAlive() && !DarktideStatus.stunned(mob) && !Downed.isDowned(mob);
	}

	/**
	 * {@code mob} runs off from {@code by} to heal, as a broken stagger sends it (a timid one with a blade stuck in it,
	 * {@code LodgedHurts}). False if it can't run.
	 */
	public static boolean runOff(ServerLevel level, Mob mob, @Nullable LivingEntity by) {
		return start(level, mob, by, false);
	}

	/**
	 * {@code mob} breaks and runs from {@code by} (null: from where it stands): to die alone ({@code hole}) or to heal. One
	 * already running to heal that is now dying goes to its hole instead. False if it can't run (it isn't a walker).
	 */
	static boolean start(ServerLevel level, Mob mob, @Nullable LivingEntity by, boolean hole) {
		if (!(mob instanceof PathfinderMob) || !(mob.getNavigation() instanceof GroundPathNavigation) || mob.isPassenger() || mob.isInWater()) {
			return false;
		}
		Flight had = FLIGHTS.get(mob);
		long now = level.getGameTime();
		if (had != null) {
			if (hole && !had.hole) {
				had.hole = true;
				had.to = null;
				had.phase = RUN;
				had.since = now;
			}
			return true;
		}
		FLIGHTS.put(mob, new Flight(by == null ? null : by.getUUID(), hole, now));
		letGo(mob);
		return true;
	}

	/** Its fight is dropped: no target, no memory of one. */
	private static void letGo(Mob mob) {
		mob.setTarget(null);
		mob.setAggressive(false);
		mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
	}

	/** From the AI step, in place of its own mind: steered toward where it's running, or kept still where it rests. */
	public static void steer(Mob mob) {
		Flight flight = FLIGHTS.get(mob);
		if (flight == null || !(mob.level() instanceof ServerLevel level) || !(mob instanceof PathfinderMob walker)) {
			return;
		}
		if (mob.getTarget() != null) {
			letGo(mob);
		}
		long now = level.getGameTime();
		LivingEntity from = flight.from == null ? null : level.getEntity(flight.from) instanceof LivingEntity l && l.isAlive() ? l : null;
		boolean person = BodyPlan.of(mob) == BodyPlan.HUMANOID;
		if (flight.phase == RUN) {
			if (flight.to == null) {
				flight.to = flight.hole ? hole(level, walker, from) : away(walker, from);
				if (flight.to == null) {
					rest(mob, flight, now);
					return;
				}
				Vec3 first = Vec3.atBottomCenterOf(flight.to);
				mob.getNavigation().moveTo(first.x, first.y, first.z, flight.hole ? HOLE_SPEED : RUN_SPEED);
			}
			// hunched as it goes to its hole
			if (person && flight.hole) {
				mob.setPose(Pose.CROUCHING);
			}
			Vec3 goal = Vec3.atBottomCenterOf(flight.to);
			if (mob.position().distanceToSqr(goal) < 2.25 || now - flight.since > RUN_MOST) {
				rest(mob, flight, now);
				return;
			}
			if (!flight.hole && from != null && now - flight.since > CORNER_AFTER && mob.distanceToSqr(from) < CORNERED * CORNERED) {
				// caught: it turns and fights
				end(mob);
				mob.setTarget(from);
				return;
			}
			if ((now + mob.getId()) % 10 == 0 && mob.getNavigation().isDone()
				&& !mob.getNavigation().moveTo(goal.x, goal.y, goal.z, flight.hole ? HOLE_SPEED : RUN_SPEED) && ++flight.misses >= 3) {
				rest(mob, flight, now);
			}
			return;
		}
		// resting: still, hunkered down
		mob.getNavigation().stop();
		if (person) {
			mob.setPose(Pose.CROUCHING);
		}
		if (flight.hole) {
			return; // it bleeds (tick)
		}
		if (from != null && flight.runs < RUNS && mob.distanceToSqr(from) < FOUND * FOUND && mob.hasLineOfSight(from)) {
			flight.runs++;
			flight.phase = RUN;
			flight.to = null;
			flight.misses = 0;
			flight.since = now;
			mob.setPose(Pose.STANDING);
			return;
		}
		if ((now - flight.since) % 20 == 0) {
			mob.heal(mob.getMaxHealth() * MEND_SHARE);
		}
		if (mob.getHealth() >= mob.getMaxHealth() * HEALED_SHARE || now - flight.since > REST_MOST) {
			end(mob);
		}
	}

	private static void rest(Mob mob, Flight flight, long now) {
		flight.phase = REST;
		flight.since = now;
		mob.getNavigation().stop();
	}

	/** Its flight is over: it stands, and its own mind takes it back. */
	private static void end(Mob mob) {
		FLIGHTS.remove(mob);
		if (mob.getPose() == Pose.CROUCHING) {
			mob.setPose(Pose.STANDING);
		}
	}

	private static void tick(MinecraftServer server) {
		if (FLIGHTS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<Mob, Flight>> it = FLIGHTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Flight> e = it.next();
			Mob mob = e.getKey();
			Flight flight = e.getValue();
			if (!mob.isAlive() || mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (!flight.hole) {
				if (Downed.isDowned(mob)) {
					it.remove();
				}
				continue;
			}
			long now = level.getGameTime();
			if (Downed.isDowned(mob)) {
				// down in its hole: it doesn't get up again
				if (flight.downSince < 0L) {
					flight.downSince = now;
				} else if (now - flight.downSince >= DOWN_LAST) {
					it.remove();
					Downed.letDie(level, mob, bleeding(level, flight));
				}
				continue;
			}
			if (flight.phase == REST && (now - flight.since) % BLEED_EVERY == 0) {
				mob.hurtServer(level, bleeding(level, flight), Math.max(1.0F, mob.getMaxHealth() * BLEED_SHARE));
			}
		}
	}

	/** Bleeding, credited to whoever staggered it. */
	private static DamageSource bleeding(ServerLevel level, Flight flight) {
		LivingEntity by = flight.from == null ? null : level.getEntity(flight.from) instanceof LivingEntity l ? l : null;
		return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Bleeding.BLEEDING_DAMAGE), by);
	}

	/** A spot on the ground about {@link #RUN_AWAY} blocks from {@code from} (or anywhere, if nobody's after it). */
	private static @Nullable BlockPos away(PathfinderMob mob, @Nullable LivingEntity from) {
		Vec3 danger = from != null ? from.position() : mob.position().add(mob.getRandom().nextGaussian(), 0.0, mob.getRandom().nextGaussian());
		Vec3 to = LandRandomPos.getPosAway(mob, RUN_AWAY, 7, danger);
		return to == null ? null : BlockPos.containing(to);
	}

	/**
	 * The darkest, most shut-in spot on the ground within {@link #HOLE_RANGE} blocks, not back toward {@code from}: the best
	 * of {@link #HOLE_TRIES} tried ({@link #cover}), the nearer the better; with nothing to lie in, a spot away.
	 */
	static @Nullable BlockPos hole(ServerLevel level, PathfinderMob mob, @Nullable LivingEntity from) {
		RandomSource random = mob.getRandom();
		BlockPos at = mob.blockPosition();
		double awayX = 0.0, awayZ = 0.0;
		if (from != null) {
			double dx = mob.getX() - from.getX(), dz = mob.getZ() - from.getZ();
			double flat = Math.hypot(dx, dz);
			if (flat > 1.0E-3) {
				awayX = dx / flat;
				awayZ = dz / flat;
			}
		}
		BlockPos best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < HOLE_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double reach = 4.0 + random.nextDouble() * (HOLE_RANGE - 4.0);
			double ox = Math.cos(angle), oz = Math.sin(angle);
			if (ox * awayX + oz * awayZ < -0.3) {
				continue; // not back toward the fight
			}
			BlockPos spot = ground(level, at.offset((int)Math.round(ox * reach), 0, (int)Math.round(oz * reach)));
			if (spot == null) {
				continue;
			}
			double score = cover(level, spot) - reach / HOLE_RANGE;
			if (score > bestScore) {
				bestScore = score;
				best = spot;
			}
		}
		return best != null ? best : away(mob, from);
	}

	/** A spot near {@code near}'s height a body can lie in: a sturdy floor, room for it, no water. */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos near) {
		for (int dy = 4; dy >= -4; dy--) {
			BlockPos p = near.above(dy);
			BlockPos below = p.below();
			if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) && open(level, p) && open(level, p.above())
				&& level.getFluidState(p).isEmpty()) {
				return p;
			}
		}
		return null;
	}

	private static boolean open(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
	}

	/** How shut in and dark {@code p} is: a point for each walled side (low or high), two for a roof, up to three for shadow. */
	static double cover(ServerLevel level, BlockPos p) {
		double score = 0.0;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (closed(level, p.relative(side)) || closed(level, p.above().relative(side))) {
				score += 1.0;
			}
		}
		for (int up = 2; up <= 4; up++) {
			if (closed(level, p.above(up))) {
				score += 2.0;
				break;
			}
		}
		score += (15 - level.getRawBrightness(p, 0)) / 5.0;
		return score;
	}

	/** A block that hides a body: anything solid, or leaves and bushes. */
	private static boolean closed(ServerLevel level, BlockPos p) {
		BlockState state = level.getBlockState(p);
		return !state.getCollisionShape(level, p).isEmpty() || state.is(BlockTags.LEAVES) || state.is(BlockTags.SWORD_EFFICIENT);
	}
}
