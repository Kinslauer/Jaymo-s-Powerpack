package com.jaymospowers.power.chrono.future;

import com.jaymospowers.power.chrono.ChronoEcho;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the future's gunners ({@link FutureGuns}) notice, after TaCZ Hostiles' and TaCZ Simple Enemy's soldiers (Dege, 2026-12-13;
 * their ideas only, our own code).
 * <ul>
 * <li><b>Gunshots</b> ({@link #shot}): a gunner with nobody to fight that hears a shot within {@link #HEARD} blocks
 * ({@link #HEARD_SUPPRESSED} for a suppressed gun) goes to have a look at where it came from, for {@link #LOOK_TICKS}.</li>
 * <li><b>Near misses</b>: a bullet that passes within {@link #NEAR_MISS} blocks of a gunner in a fight without hitting it sends it
 * down behind cover ({@link FutureCover#nearMiss}) and spoils its next burst ({@link FutureTactics#shaken}).</li>
 * <li><b>A sight cone</b> ({@link #notices}): a gunner only takes up a foe it can see in front of it ({@link #CONE} degrees either
 * side of where it looks), unless the foe is right by it ({@link #FELT}), hurt it, was heard or passed on to it, or a squadmate is
 * already on it. Once it has the foe, it keeps it all round.</li>
 * <li><b>Squads</b> ({@link #spotted}): a gunner fighting a foe it can see tells its own kind within {@link #SQUAD} blocks that
 * aren't fighting, and they come to where it saw the foe.</li>
 * </ul>
 * Echoes are a player's own and leave all this be.
 */
final class FutureSenses {
	/** How far (blocks) a shot is heard, and a suppressed one. */
	static final double HEARD = 48.0, HEARD_SUPPRESSED = 16.0;
	/** A gunner looks into a sound or a squadmate's call this long (ticks), at this pace, and scatters this far (blocks) round the spot. */
	static final int LOOK_TICKS = 200;
	static final double LOOK_SPEED = 1.0, SCATTER = 3.0;
	/** A bullet this close (blocks) to a gunner, missing it, is a near miss. */
	static final double NEAR_MISS = 1.5;
	/** The sight cone (degrees either side of its look), and how near (blocks) a foe is noticed from anywhere. */
	static final double CONE = 90.0, FELT = 4.0;
	/** How far (blocks) a squad's word carries, and how often (ticks) a gunner passes it on. */
	static final double SQUAD = 16.0;
	static final int SQUAD_EVERY = 20;

	private static final class State {
		@Nullable Vec3 look;
		long lookUntil, nextCall;
		@Nullable LivingEntity noticed;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private FutureSenses() {
	}

	private static State state(Mob mob) {
		return STATES.computeIfAbsent(mob, m -> new State());
	}

	private static boolean listens(Mob mob) {
		return mob.isAlive() && mob.entityTags().contains(FutureGuns.TAG) && !(mob instanceof ChronoEcho);
	}

	/** {@code mob} is to go and look at {@code at} for a while (unless it's already fighting). */
	private static void lookAt(Mob mob, Vec3 at, long now) {
		State s = state(mob);
		double dx = (mob.getRandom().nextDouble() * 2.0 - 1.0) * SCATTER, dz = (mob.getRandom().nextDouble() * 2.0 - 1.0) * SCATTER;
		s.look = at.add(dx, 0.0, dz);
		s.lookUntil = now + LOOK_TICKS;
	}

	/**
	 * A shot from {@code shooter}, its bullet going from {@code from} to {@code to} (a gunner's or a player's): heard by the gunners
	 * around, and a near miss to any it passes close by.
	 */
	static void shot(ServerLevel level, LivingEntity shooter, Vec3 from, Vec3 to, boolean suppressed) {
		com.jaymospowers.core.hats.Hats.passed(level, shooter, from, to);
		long now = level.getGameTime();
		double heard = suppressed ? HEARD_SUPPRESSED : HEARD;
		Vec3 at = shooter.position();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, shooter.getBoundingBox().inflate(heard),
			m -> m != shooter && listens(m) && m.getTarget() == null && m.distanceToSqr(at) <= heard * heard)) {
			lookAt(mob, at, now);
		}
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(from, to).inflate(NEAR_MISS),
			m -> m != shooter && listens(m) && m.getTarget() != null && m.hurtTime == 0)) {
			AABB body = mob.getBoundingBox();
			if (body.inflate(NEAR_MISS).clip(from, to).isPresent() && body.clip(from, to).isEmpty()) {
				LivingEntity foe = mob.getTarget();
				FutureCover.nearMiss(level, mob, foe != null ? foe : shooter);
				FutureTactics.shaken(mob, now);
			}
		}
	}

	/** A gunner with nobody to fight: off to look into what it heard or was told, if anything. */
	static void idle(ServerLevel level, Mob mob) {
		State s = STATES.get(mob);
		if (s == null) {
			return;
		}
		s.noticed = null;
		Vec3 look = s.look;
		if (look == null || mob instanceof ChronoEcho) {
			return;
		}
		if (level.getGameTime() >= s.lookUntil || mob.position().distanceToSqr(look) < 4.0) {
			s.look = null;
			return;
		}
		if (mob.getNavigation().isDone() || mob.tickCount % 20 < 2) {
			mob.getNavigation().moveTo(look.x, look.y, look.z, LOOK_SPEED);
		}
	}

	/** Whether {@code mob} has noticed {@code foe}, the target it has just been given; once it has, it keeps it. */
	static boolean notices(ServerLevel level, Mob mob, LivingEntity foe) {
		if (mob instanceof ChronoEcho) {
			return true;
		}
		State s = state(mob);
		if (s.noticed == foe) {
			return true;
		}
		if (seen(level, mob, foe, s)) {
			s.noticed = foe;
			s.look = null;
			return true;
		}
		return false;
	}

	private static boolean seen(ServerLevel level, Mob mob, LivingEntity foe, State s) {
		if (mob.distanceToSqr(foe) <= FELT * FELT || mob.getLastHurtByMob() == foe || s.look != null && level.getGameTime() < s.lookUntil) {
			return true;
		}
		Vec3 look = mob.getLookAngle().multiply(1.0, 0.0, 1.0), to = foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-4 || to.lengthSqr() < 1.0E-4 || look.normalize().dot(to.normalize()) >= Math.cos(Math.toRadians(CONE))) {
			return true;
		}
		// a squadmate already on it
		return !level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SQUAD),
			m -> m != mob && m.isAlive() && m.getType() == mob.getType() && m.getTarget() == foe).isEmpty();
	}

	/** {@code mob} can see the foe it fights: now and then it tells its own kind round it that aren't fighting, and they come. */
	static void spotted(ServerLevel level, Mob mob, LivingEntity foe) {
		if (mob instanceof ChronoEcho) {
			return;
		}
		State s = state(mob);
		long now = level.getGameTime();
		if (now < s.nextCall) {
			return;
		}
		s.nextCall = now + SQUAD_EVERY;
		Vec3 at = foe.position();
		for (Mob mate : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SQUAD),
			m -> m != mob && listens(m) && m.getType() == mob.getType() && m.getTarget() == null)) {
			lookAt(mate, at, now);
		}
	}
}
