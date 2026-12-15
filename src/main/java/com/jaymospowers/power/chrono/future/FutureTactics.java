package com.jaymospowers.power.chrono.future;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How the future's gunners ({@link FutureGuns}) move and aim, after the way TaCZ Hostiles' and TaCZ Simple Enemy's soldiers fight
 * (Dege, 2026-12-13: "these npcs engage from proper distances and use the weapons properly"; their ideas only, our own code: the
 * first is All Rights Reserved, the second GPL-3.0).
 * <ul>
 * <li><b>A band for each gun</b> ({@link #band}): a shotgunner fights close, a sniper far off. Too far, the gunner goes to a spot
 * inside its band with a clear line to its foe; too close, it backs off to one, and only along a path that exists.</li>
 * <li><b>Strafing</b>: inside its band it sidesteps while it aims, switching sides every {@link #STRAFE_LEAST} to
 * {@link #STRAFE_MOST} ticks. Snipers and machine gunners stay planted.</li>
 * <li><b>Aim</b> ({@link #spread}): wider far off, narrower the longer it has held its foe in sight, wider while it walks and
 * just after it is hurt or a bullet goes by close.</li>
 * <li><b>Friends downrange</b> ({@link #friendInLine}): before a burst it looks down its line, and holds fire and steps aside
 * while a friend stands in it. Its bullets still hurt whatever they meet: a friend who steps in mid-burst, or a stray, is hit.</li>
 * <li><b>Losing sight</b>: it holds where it is a moment ({@link #PATIENCE}), then goes round one side of where it last saw its
 * foe ({@link #FLANK_TICKS}), and only then comes straight on.</li>
 * </ul>
 * Built-in guns (the mechs' and the Omens' cannons) move as their machines do and aim as before.
 */
final class FutureTactics {
	/** The range (blocks, least to most) a kind of gun likes to be fought from. */
	record Band(double least, double most) {
		double middle() {
			return (this.least + this.most) * 0.5;
		}
	}

	static final Band PISTOL_BAND = new Band(5.0, 16.0), SMG_BAND = new Band(6.0, 18.0), RIFLE_BAND = new Band(10.0, 30.0),
		MG_BAND = new Band(14.0, 34.0), SHOTGUN_BAND = new Band(3.0, 10.0), SNIPER_BAND = new Band(24.0, 56.0);
	/** Leeway (blocks) either side of the band before the gunner moves. */
	static final double MARGIN = 1.5;
	/** Spots tried for a band (the best {@link #PATHS} of them path-checked), and the arc (degrees, either side of the foe's line) they lie in. */
	static final int SAMPLES = 10, PATHS = 3;
	static final double ARC = 60.0;
	/** A band spot is looked for at most this often (ticks), and walked to this long at most. */
	static final int REPICK = 20, GOING = 80;
	/** Strafing: side changes every this many ticks, the step (blocks) and its pace (a share of the gunner's speed). */
	static final int STRAFE_LEAST = 20, STRAFE_MOST = 40;
	static final double STRAFE_STEP = 2.5, STRAFE_SPEED = 0.8;
	/** Lost sight: held this long (ticks), then a flank this long at most, round this far (degrees) at this pace. */
	static final int PATIENCE = 30, FLANK_TICKS = 120;
	static final double FLANK_ANGLE_MIN = 60.0, FLANK_ANGLE_MAX = 100.0, SPEED = 1.0;
	/**
	 * Aim: spread at point blank and at the gun's full range (a share of the gun's own); held on its foe {@link #STEADY_TICKS}
	 * it narrows to {@link #STEADY}; walking widens it by {@link #MOVING}, and being hurt within {@link #SHAKEN_TICKS} by {@link #SHAKEN}.
	 */
	static final float NEAR_SPREAD = 0.6F, FAR_SPREAD = 1.4F, STEADY = 0.75F, MOVING = 1.35F, SHAKEN = 1.4F;
	static final int STEADY_TICKS = 40, SHAKEN_TICKS = 40;
	static final double MOVING_SPEED_SQR = 0.0025;
	/** How wide (blocks) a body in the line of fire counts, and how long (ticks) a gunner that held fire for a friend sidesteps. */
	static final double LINE_WIDTH = 0.4;
	static final int SIDESTEP_TICKS = 20;

	enum Lost {
		NONE, WAIT, FLANK, PUSH
	}

	private static final class State {
		@Nullable Vec3 lastSeen;
		long lastSeenAt, sightSince = -1L, nextPick, goingUntil, flipAt, lostSince, blockedAt = Long.MIN_VALUE, shakenAt = Long.MIN_VALUE;
		@Nullable Vec3 going;
		int side = 1;
		Lost lost = Lost.NONE;
		@Nullable LivingEntity foe;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private FutureTactics() {
	}

	/** The band for {@code kind}; a kind we don't know (a machine's cannon) keeps about half its range. */
	static Band band(FutureGuns.Kind kind) {
		if (kind == FutureGuns.PISTOL) {
			return PISTOL_BAND;
		}
		if (kind == FutureGuns.SMG) {
			return SMG_BAND;
		}
		if (kind == FutureGuns.RIFLE) {
			return RIFLE_BAND;
		}
		if (kind == FutureGuns.MG) {
			return MG_BAND;
		}
		if (kind == FutureGuns.SHOTGUN) {
			return SHOTGUN_BAND;
		}
		if (kind == FutureGuns.SNIPER) {
			return SNIPER_BAND;
		}
		return new Band(Math.min(6.0, kind.range() * 0.3), kind.range() * 0.6);
	}

	private static State state(Mob mob, LivingEntity foe) {
		State s = STATES.computeIfAbsent(mob, m -> new State());
		if (s.foe != foe) {
			s.foe = foe;
			s.lastSeen = null;
			s.sightSince = -1L;
			s.lost = Lost.NONE;
			s.going = null;
		}
		return s;
	}

	/** A bullet just went past it ({@link FutureSenses}): its next shots stray as if it had been hurt. */
	static void shaken(Mob mob, long now) {
		STATES.computeIfAbsent(mob, m -> new State()).shakenAt = now;
	}

	/** The fight is over, or the gun is gone. */
	static void forget(Mob mob) {
		STATES.remove(mob);
	}

	/** Every tick it fights (and isn't hiding): where it goes. */
	static void move(ServerLevel level, Mob mob, LivingEntity foe, FutureGuns.Kind kind, double d, boolean sight) {
		State s = state(mob, foe);
		long now = level.getGameTime();
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (sight) {
			if (s.sightSince < 0L) {
				s.sightSince = now;
			}
			s.lastSeen = foe.position();
			s.lastSeenAt = now;
			s.lost = Lost.NONE;
			inSight(level, mob, foe, kind, d, s, now);
		} else {
			s.sightSince = -1L;
			outOfSight(level, mob, foe, kind, s, now);
		}
	}

	private static void inSight(ServerLevel level, Mob mob, LivingEntity foe, FutureGuns.Kind kind, double d, State s, long now) {
		Band band = band(kind);
		boolean far = d > band.most + MARGIN, near = d < band.least - MARGIN;
		if (far || near) {
			Vec3 going = s.going;
			if (going != null && now < s.goingUntil && going.distanceToSqr(mob.position()) > 2.25) {
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(going.x, going.y, going.z, SPEED);
				}
				return;
			}
			if (now < s.nextPick) {
				return;
			}
			s.nextPick = now + REPICK;
			Vec3 spot = bandSpot(level, mob, foe, band);
			if (spot != null) {
				s.going = spot;
				s.goingUntil = now + GOING;
				mob.getNavigation().moveTo(spot.x, spot.y, spot.z, SPEED);
			} else if (far) {
				// nowhere better in sight: close in on it straight
				mob.getNavigation().moveTo(foe, SPEED);
			}
			return;
		}
		s.going = null;
		boolean heldFire = now - s.blockedAt < SIDESTEP_TICKS;
		if (!heldFire && (kind == FutureGuns.SNIPER || kind == FutureGuns.MG)) {
			mob.getNavigation().stop();
			return;
		}
		strafe(level, mob, foe, s, now, heldFire);
	}

	/** A sidestep across its foe's line, to the side it's on, which changes now and then (and at once if that side is blocked). */
	private static void strafe(ServerLevel level, Mob mob, LivingEntity foe, State s, long now, boolean heldFire) {
		if (now < s.flipAt) {
			return;
		}
		RandomSource random = mob.getRandom();
		s.side = -s.side;
		s.flipAt = now + STRAFE_LEAST + random.nextInt(STRAFE_MOST - STRAFE_LEAST + 1);
		Vec3 toFoe = foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		if (toFoe.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 across = new Vec3(-toFoe.z, 0.0, toFoe.x).normalize();
		for (int tries = 0; tries < 2; tries++) {
			Vec3 to = mob.position().add(across.scale(STRAFE_STEP * s.side));
			BlockPos ground = ground(level, to, 1);
			if (ground != null && clearShot(level, mob, Vec3.atBottomCenterOf(ground), foe)) {
				Path path = mob.getNavigation().createPath(ground, 0);
				if (path != null && path.canReach()) {
					mob.getNavigation().moveTo(path, heldFire ? SPEED : STRAFE_SPEED);
					return;
				}
			}
			s.side = -s.side;
		}
		mob.getNavigation().stop();
	}

	private static void outOfSight(ServerLevel level, Mob mob, LivingEntity foe, FutureGuns.Kind kind, State s, long now) {
		if (s.lastSeen == null) {
			// never seen in this fight: it goes looking as it always did
			if (mob.getNavigation().isDone() || mob.tickCount % 10 < 2) {
				mob.getNavigation().moveTo(foe, SPEED);
			}
			return;
		}
		Vec3 last = s.lastSeen;
		if (s.lost == Lost.NONE) {
			s.lost = Lost.WAIT;
			s.lostSince = now;
			mob.getNavigation().stop();
		}
		if (s.lost == Lost.WAIT) {
			if (now - s.lostSince < PATIENCE) {
				return;
			}
			Vec3 flank = flankSpot(level, mob, last, band(kind));
			if (flank != null) {
				s.lost = Lost.FLANK;
				s.lostSince = now;
				s.going = flank;
				mob.getNavigation().moveTo(flank.x, flank.y, flank.z, SPEED);
				return;
			}
			s.lost = Lost.PUSH;
		}
		if (s.lost == Lost.FLANK) {
			boolean there = s.going == null || s.going.distanceToSqr(mob.position()) < 2.25;
			Vec3 going = s.going;
			if (going != null && !there && now - s.lostSince < FLANK_TICKS) {
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(going.x, going.y, going.z, SPEED);
				}
				return;
			}
			s.lost = Lost.PUSH;
			s.going = null;
		}
		// it has waited and gone round: now straight on, to where it last saw them, then after them
		if (mob.getNavigation().isDone() || mob.tickCount % 10 < 2) {
			if (mob.position().distanceToSqr(last) > 4.0) {
				mob.getNavigation().moveTo(last.x, last.y, last.z, SPEED);
			} else {
				mob.getNavigation().moveTo(foe, SPEED);
			}
		}
	}

	/** A spot inside {@code band} of the foe, with a clear shot at it, that the gunner can walk to; nearest to it first. */
	private static @Nullable Vec3 bandSpot(ServerLevel level, Mob mob, LivingEntity foe, Band band) {
		RandomSource random = mob.getRandom();
		Vec3 fromFoe = mob.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
		double base = fromFoe.lengthSqr() < 1.0E-4 ? random.nextDouble() * Math.PI * 2.0 : Math.atan2(fromFoe.z, fromFoe.x);
		List<Vec3> spots = new ArrayList<>();
		List<Double> scores = new ArrayList<>();
		for (int i = 0; i < SAMPLES; i++) {
			double angle = base + Math.toRadians((random.nextDouble() * 2.0 - 1.0) * ARC);
			double r = band.least + MARGIN + random.nextDouble() * Math.max(0.5, band.most - band.least - MARGIN * 2.0);
			Vec3 at = foe.position().add(Math.cos(angle) * r, 0.0, Math.sin(angle) * r);
			BlockPos ground = ground(level, at, 3);
			if (ground == null) {
				continue;
			}
			Vec3 p = Vec3.atBottomCenterOf(ground);
			if (!clearShot(level, mob, p, foe)) {
				continue;
			}
			double score = -p.distanceTo(mob.position());
			int k = 0;
			while (k < scores.size() && scores.get(k) >= score) {
				k++;
			}
			spots.add(k, p);
			scores.add(k, score);
		}
		for (int i = 0; i < Math.min(PATHS, spots.size()); i++) {
			Vec3 p = spots.get(i);
			Path path = mob.getNavigation().createPath(BlockPos.containing(p), 0);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}

	/** A spot round one side of where the foe was last seen, at the middle of the band, that the gunner can walk to. */
	private static @Nullable Vec3 flankSpot(ServerLevel level, Mob mob, Vec3 lastSeen, Band band) {
		RandomSource random = mob.getRandom();
		Vec3 fromFoe = mob.position().subtract(lastSeen).multiply(1.0, 0.0, 1.0);
		double base = fromFoe.lengthSqr() < 1.0E-4 ? random.nextDouble() * Math.PI * 2.0 : Math.atan2(fromFoe.z, fromFoe.x);
		int side = random.nextBoolean() ? 1 : -1;
		double r = Mth.clamp(band.middle(), 4.0, 20.0);
		for (int tries = 0; tries < 4; tries++) {
			if (tries == 2) {
				side = -side;
			}
			double turn = Math.toRadians(FLANK_ANGLE_MIN + random.nextDouble() * (FLANK_ANGLE_MAX - FLANK_ANGLE_MIN)) * side;
			Vec3 at = lastSeen.add(Math.cos(base + turn) * r, 0.0, Math.sin(base + turn) * r);
			BlockPos ground = ground(level, at, 3);
			if (ground == null) {
				continue;
			}
			Path path = mob.getNavigation().createPath(ground, 0);
			if (path != null && path.canReach()) {
				return Vec3.atBottomCenterOf(ground);
			}
		}
		return null;
	}

	/** Somewhere to stand in the column at {@code at}, within {@code reach} blocks up or down: two blocks of air on ground, not in water. */
	private static @Nullable BlockPos ground(ServerLevel level, Vec3 at, int reach) {
		BlockPos column = BlockPos.containing(at);
		for (int i = 0; i <= reach * 2; i++) {
			int dy = (i + 1) / 2 * (i % 2 == 0 ? -1 : 1);
			BlockPos p = column.offset(0, dy, 0);
			if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				&& !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty() && level.getFluidState(p).isEmpty()) {
				return p;
			}
		}
		return null;
	}

	/** Standing at {@code base}, nothing solid lies between the gunner's eyes and its foe's. */
	private static boolean clearShot(ServerLevel level, Mob mob, Vec3 base, LivingEntity foe) {
		Vec3 eye = base.add(0.0, mob.getEyeHeight(), 0.0);
		return level.clip(new ClipContext(eye, foe.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
	}

	/**
	 * How wide (degrees) a gunner's shot strays this time: the gun's own spread, wider far off, narrower the longer it has held its
	 * foe in sight, wider while it walks and just after it was hurt.
	 */
	static float spread(Mob mob, LivingEntity foe, FutureGuns.Kind kind, float own) {
		double d = mob.distanceTo(foe);
		float spread = own * (float) Mth.lerp(Mth.clamp(d / Math.max(1.0, kind.range()), 0.0, 1.0), NEAR_SPREAD, FAR_SPREAD);
		State s = STATES.get(mob);
		long now = mob.level().getGameTime();
		if (s != null && s.foe == foe && s.sightSince >= 0L) {
			float held = Mth.clamp((now - s.sightSince) / (float) STEADY_TICKS, 0.0F, 1.0F);
			spread *= Mth.lerp(held, 1.0F, STEADY);
		}
		if (mob.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQR) {
			spread *= MOVING;
		}
		boolean missed = s != null && now - s.shakenAt < SHAKEN_TICKS;
		if (missed || mob.getLastHurtByMobTimestamp() > 0 && mob.tickCount - mob.getLastHurtByMobTimestamp() < SHAKEN_TICKS) {
			spread *= SHAKEN;
		}
		return spread;
	}

	/**
	 * Whether a friend stands between the gunner and its foe, so it holds its fire (and sidesteps for a moment). A friend: one on
	 * its team, one of its own kind, or one fighting the same foe; never one that is after the gunner itself.
	 */
	static boolean friendInLine(ServerLevel level, Mob mob, LivingEntity foe) {
		Vec3 eye = mob.getEyePosition(), at = foe.getBoundingBox().getCenter();
		double reach = eye.distanceToSqr(at);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, at).inflate(1.0),
			c -> c != mob && c != foe && c.isAlive() && !c.isSpectator() && friend(mob, c, foe))) {
			Vec3 hit = e.getBoundingBox().inflate(LINE_WIDTH).clip(eye, at).orElse(null);
			if (hit != null && eye.distanceToSqr(hit) < reach) {
				State s = STATES.computeIfAbsent(mob, m -> new State());
				if (level.getGameTime() - s.blockedAt >= SIDESTEP_TICKS) {
					// step aside now, not at the next change of side
					s.flipAt = level.getGameTime();
				}
				s.blockedAt = level.getGameTime();
				return true;
			}
		}
		return false;
	}

	private static boolean friend(Mob mob, LivingEntity e, LivingEntity foe) {
		if (e instanceof Mob hunter && hunter.getTarget() == mob) {
			return false;
		}
		if (mob.isAlliedTo(e) || e.getType() == mob.getType()) {
			return true;
		}
		return !(e instanceof Player) && e instanceof Mob other && other.getTarget() == foe;
	}
}
