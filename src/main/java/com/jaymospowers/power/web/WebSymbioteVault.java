package com.jaymospowers.power.web;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A symbiote isn't stopped by a wall. Andy (2026-12-11): "when the symbiotes infest something they seem to get stuck". A
 * mob the symbiote rides ({@link WebInhabit}), a risen body it holds ({@link WebBehemoth}) or a roaming one
 * ({@link WebSymbioteBlob}) going after something it can't walk to (up on a ledge it can't step onto, over a wall, out of a
 * nook) stood under it for good, its path ending short. Now, once it has made no headway for {@link #STUCK_TICKS} with
 * what it's after within {@link #RANGE} and no way there on foot, it throws a tendril up to a spot beside it and hauls
 * itself over in an arc ({@link #flying}), the way a web slinger's symbiote goes up a wall. Only where the arc is clear of
 * blocks (not through a roof or a wall), and not again for {@link #COOLDOWN_TICKS}.
 * <p>
 * A host also goes after a rival symbiote near ({@link #rivalNear}) when it has nothing else to fight: the two strains go
 * for each other ({@link WebSymbioteStrains#rivals}), where a host used to stand and only lash at whatever came in reach.
 */
public final class WebSymbioteVault {
	// ---- tuning ----
	/** It vaults to what it's after only this close (blocks), and not when it's already this close. */
	static final double RANGE = 14.0, NEAR = 2.2;
	/** Moving less than {@code HEADWAY} blocks in {@code STUCK_TICKS} ticks is stuck; it looks every {@code CHECK_EVERY}. */
	static final double HEADWAY = 1.0;
	static final int STUCK_TICKS = 30, CHECK_EVERY = 10;
	/** Ticks before it can vault again. */
	static final int COOLDOWN_TICKS = 60;
	/** The haul: ticks per block, within these bounds; the arc's top over the higher end (blocks), and higher if that's blocked. */
	static final double TICKS_PER_BLOCK = 1.1;
	static final int MIN_TICKS = 8, MAX_TICKS = 18;
	static final double APEX = 1.2, APEX_HIGH = 3.0;
	/** It lands no farther than this from what it's after (blocks across, and up or down). */
	static final int LAND_SPREAD = 2, LAND_RISE = 1;

	private record Flight(Vec3 from, Vec3 apex, Vec3 to, long start, int ticks, @Nullable Entity goal) {
	}

	private static final class Watch {
		Vec3 at;
		long since;
		long next;
		long ready;
	}

	private static final Map<Mob, Flight> FLYING = new WeakHashMap<>();
	private static final Map<Mob, Watch> WATCH = new WeakHashMap<>();

	private WebSymbioteVault() {
	}

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(WebSymbioteVault::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			FLYING.clear();
			WATCH.clear();
		});
	}

	/** Mid-haul (its navigation is left alone). */
	static boolean flying(Mob mob) {
		return FLYING.containsKey(mob);
	}

	/** The nearest rival symbiote (see {@link WebSymbioteStrains#rivals}) within {@link WebSymbioteStrains#RIVAL_RANGE} of {@code host}, or null. */
	static @Nullable LivingEntity rivalNear(ServerLevel level, Mob host) {
		double range = WebSymbioteStrains.RIVAL_RANGE;
		return level.getEntitiesOfClass(LivingEntity.class, host.getBoundingBox().inflate(range),
				e -> e != host && e.isAlive() && !e.isSpectator() && !(e instanceof Player p && p.isCreative())
					&& e.distanceToSqr(host) <= range * range && WebSymbioteStrains.rivals(host, e))
			.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(host))).orElse(null);
	}

	/**
	 * Every tick, for {@code mob} going after {@code goal} (null: nothing): if it's been stuck short of it with no way there
	 * on foot, it vaults (see the class notes). Returns whether it's mid-haul.
	 */
	static boolean chase(ServerLevel level, Mob mob, @Nullable Entity goal) {
		if (FLYING.containsKey(mob)) {
			return true;
		}
		long now = level.getGameTime();
		Watch watch = WATCH.computeIfAbsent(mob, m -> new Watch());
		if (goal == null || !goal.isAlive() || goal.level() != level || mob.isPassenger() || mob.isVehicle() || mob.isNoAi() || !mob.isAlive()
			|| com.jaymospowers.freerun.moves.NpcClimb.climbing(mob)) {
			watch.at = null;
			return false;
		}
		if (now < watch.next) {
			return false;
		}
		watch.next = now + CHECK_EVERY;
		Vec3 here = mob.position();
		if (watch.at == null || here.distanceTo(watch.at) > HEADWAY) {
			// it's getting somewhere
			watch.at = here;
			watch.since = now;
			return false;
		}
		double distance = mob.distanceTo(goal);
		if (now - watch.since < STUCK_TICKS || now < watch.ready || distance > RANGE || distance <= NEAR + goal.getBbWidth() * 0.5) {
			return false;
		}
		// no way there on foot?
		Path path = mob.getNavigation().createPath(goal, 1);
		if (path != null && path.canReach()) {
			return false;
		}
		watch.ready = now + COOLDOWN_TICKS;
		watch.at = null;
		return start(level, mob, goal, now);
	}

	/** Finds a spot beside {@code goal} it can stand on and a clear arc to it; if there is one, the haul starts. */
	private static boolean start(ServerLevel level, Mob mob, Entity goal, long now) {
		Vec3 from = mob.position();
		Vec3 to = landing(level, mob, goal);
		if (to == null) {
			return false;
		}
		Vec3 apex = null;
		for (double lift : new double[] {APEX, APEX_HIGH}) {
			Vec3 top = new Vec3((from.x + to.x) * 0.5, Math.max(from.y, to.y) + lift, (from.z + to.z) * 0.5);
			if (clear(level, mob, from, top, to)) {
				apex = top;
				break;
			}
		}
		if (apex == null) {
			return false;
		}
		int ticks = Mth.clamp((int)Math.round(from.distanceTo(to) * TICKS_PER_BLOCK), MIN_TICKS, MAX_TICKS);
		FLYING.put(mob, new Flight(from, apex, to, now, ticks, goal));
		mob.getNavigation().stop();
		// the tendril shoots out and bites where it'll land
		Vec3 eye = mob.getEyePosition();
		strand(level, mob, eye, to.add(0.0, 0.2, 0.0));
		level.sendParticles(ParticleTypes.SQUID_INK, to.x, to.y + 0.1, to.z, 10, 0.2, 0.05, 0.2, 0.04);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 1.1F, 0.7F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.5F);
		return true;
	}

	/** A spot within {@link #LAND_SPREAD} of {@code goal} with a floor under it and room for {@code mob}, the nearest to {@code mob}; or null. */
	private static @Nullable Vec3 landing(ServerLevel level, Mob mob, Entity goal) {
		BlockPos base = goal.blockPosition();
		AABB box = mob.getBoundingBox();
		Vec3 here = mob.position();
		Vec3 best = null;
		double bestD = Double.MAX_VALUE;
		for (int dy = -LAND_RISE; dy <= LAND_RISE; dy++) {
			for (int dx = -LAND_SPREAD; dx <= LAND_SPREAD; dx++) {
				for (int dz = -LAND_SPREAD; dz <= LAND_SPREAD; dz++) {
					BlockPos at = base.offset(dx, dy, dz);
					BlockPos floor = at.below();
					if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) || !level.getFluidState(at).isEmpty()) {
						continue;
					}
					Vec3 spot = Vec3.atBottomCenterOf(at);
					if (!level.noCollision(mob, box.move(spot.subtract(here)))) {
						continue;
					}
					// beside it, not on it; and nearest to where it is
					double d = spot.distanceToSqr(here) + (spot.distanceToSqr(goal.position()) < 0.5 ? 100.0 : 0.0);
					if (d < bestD) {
						bestD = d;
						best = spot;
					}
				}
			}
		}
		return best;
	}

	/** The body fits all along the arc (sampled), so it isn't hauled through a wall or a roof. */
	private static boolean clear(ServerLevel level, Mob mob, Vec3 from, Vec3 apex, Vec3 to) {
		AABB box = mob.getBoundingBox();
		Vec3 here = mob.position();
		// (a little give: it starts against a wall and squeezes over an edge)
		AABB body = box.deflate(0.1, 0.05, 0.1);
		for (int i = 1; i < 12; i++) {
			Vec3 at = WebHaul.arc(from, apex, to, i / 12.0);
			if (!level.noCollision(mob, body.move(at.subtract(here)))) {
				return false;
			}
		}
		return true;
	}

	private static void tick(ServerLevel level) {
		if (FLYING.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		Iterator<Map.Entry<Mob, Flight>> it = FLYING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Mob, Flight> entry = it.next();
			Mob mob = entry.getKey();
			if (mob.level() != level) {
				continue;
			}
			Flight flight = entry.getValue();
			long t = now - flight.start();
			if (mob.isRemoved() || !mob.isAlive() || mob.isPassenger() || t >= flight.ticks()) {
				it.remove();
				if (mob.isAlive() && !mob.isRemoved() && t >= flight.ticks()) {
					// down beside it
					mob.setPos(flight.to());
					mob.setDeltaMovement(Vec3.ZERO);
					level.sendParticles(ParticleTypes.SQUID_INK, flight.to().x, flight.to().y + 0.2, flight.to().z, 14, 0.3, 0.1, 0.3, 0.05);
					level.playSound(null, flight.to().x, flight.to().y, flight.to().z, SoundEvents.SLIME_BLOCK_FALL, SoundSource.HOSTILE, 1.0F, 0.6F);
				}
				mob.resetFallDistance();
				continue;
			}
			double u = (t + 1) / (double)flight.ticks();
			Vec3 at = WebHaul.arc(flight.from(), flight.apex(), flight.to(), u);
			mob.setPos(at);
			mob.setDeltaMovement(Vec3.ZERO);
			mob.resetFallDistance();
			mob.getNavigation().stop();
			if (flight.goal() != null && flight.goal().isAlive()) {
				mob.getLookControl().setLookAt(flight.goal(), 30.0F, 30.0F);
			}
			if (t % 2 == 0) {
				// the tendril it hauls itself along, still biting where it'll land
				strand(level, mob, at.add(0.0, mob.getBbHeight() * 0.6, 0.0), flight.to().add(0.0, 0.2, 0.0));
			}
		}
	}

	private static void strand(ServerLevel level, Entity mob, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		int n = Math.max(2, (int)(step.length() / 0.3));
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.add(step.scale(i / (double)n));
			level.sendParticles(WebSymbioteStrains.dust(mob, 0.9F), at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
	}
}
