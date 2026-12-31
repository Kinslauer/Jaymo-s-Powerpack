package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Ambushes;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.fight.tactics.MobShields;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** One set of orders per camp party or vanilla wave. No persistent references to fighters or chunks. */
public final class RaidFormation {
	private static final int STEP = 6, REPLAN = 80, RELEASE = 100;
	private static final int BRACE = 40, MAX_BRACE = 100, RUSH = 160;
	private @Nullable Vec3 waypoint, line;
	private @Nullable BlockPos destination;
	private @Nullable UUID focus;
	private float heading;
	private double bestDistance;
	private long progressed;
	private long planned, formed, rushUntil, looseUntil;
	private int retries, wave = -1;
	private boolean inside;

	public void wave(ServerLevel level, Raid raid) {
		long now = level.getGameTime();
		if (now % Raids.TICK != 0 || !raid.isActive() || raid.isOver()) {
			return;
		}
		if (wave != raid.getGroupsSpawned()) {
			wave = raid.getGroupsSpawned();
			inside = false;
			destination = null;
			waypoint = line = null;
			rushUntil = looseUntil = retries = 0;
		}
		List<Mob> party = raid.getAllRaiders().stream()
			.filter(m -> m instanceof AbstractIllager && m.getWave() == wave && m.level() == level && m.isAlive() && !m.isRemoved())
			.sorted(Comparator.comparing(Mob::getUUID)).map(Mob.class::cast).toList();
		inside |= near(party, raid.getCenter(), Raids.ARRIVE_RANGE);
		drive(level, party, raid.getCenter(), !inside, now);
	}

	static boolean available(Mob m) {
		return !m.isPassenger() && !m.isSleeping() && !m.isNoAi() && !Downed.isDowned(m) && !Ambushes.hiding(m) && !Comrades.busy(m);
	}

	static boolean near(List<Mob> party, BlockPos goal, double radius) {
		Vec3 at = Vec3.atBottomCenterOf(goal);
		return party.stream().filter(m -> m.distanceToSqr(at) <= radius * radius).count() > party.size() / 2;
	}

	/** True while the band owns movement, including the rush. Hidden bands already have orders from Ambushes. */
	boolean drive(ServerLevel level, List<Mob> party, BlockPos goal, boolean marching, long now) {
		if (party.stream().anyMatch(Ambushes::hiding)) {
			rushUntil = now + Ambushes.RUSH_TICKS;
			waypoint = line = null;
			return true;
		}
		List<Mob> band = party.stream().filter(RaidFormation::available).sorted(Comparator.comparing(Formations::archer)).toList();
		if (band.size() < 2) {
			line = waypoint = null;
			return false;
		}
		// The middle fighter sets the pace. A scout running ahead cannot drag the column through a gate.
		Vec3 end = Vec3.atBottomCenterOf(goal);
		List<Mob> order = band.stream().sorted(Comparator.comparingDouble(m -> m.distanceToSqr(end))).toList();
		Mob middle = order.get(order.size() / 2);
		// Holding a place clears melee pursuit. Keep the sighting while the ranks close up.
		LivingEntity foe = line != null && focus != null && level.getEntity(focus) instanceof LivingEntity enemy
			&& enemy.isAlive() && !StoryHard.shackled(enemy) && enemy.distanceToSqr(middle) <= 24 * 24
			&& band.stream().anyMatch(m -> m.canAttack(enemy) && m.hasLineOfSight(enemy)) ? enemy : null;
		for (Mob m : band) {
			LivingEntity seen = Comrades.target(m);
			if (seen != null && !StoryHard.shackled(seen) && seen.distanceToSqr(middle) <= 24 * 24 && m.hasLineOfSight(seen)
				&& (foe == null || seen.distanceToSqr(middle) < foe.distanceToSqr(middle))) {
				foe = seen;
			}
		}
		if (foe != null) {
			destination = null;
			waypoint = null;
			if (now >= rushUntil) {
				contact(level, band, middle, foe, now);
			} else {
				for (Mob m : band) {
					if (Comrades.target(m) == null) {
						support(m, foe);
					}
				}
			}
			return true;
		}
		line = null;
		if (!marching || now < looseUntil) {
			return false;
		}
		if (!goal.equals(destination)) {
			destination = goal;
			bestDistance = middle.distanceToSqr(end);
			progressed = now;
			waypoint = null;
			retries = 0;
		}
		double distance = middle.distanceToSqr(end);
		if (distance < bestDistance - 1) {
			bestDistance = distance;
			progressed = now;
		}
		if (waypoint == null || now - planned >= REPLAN) {
			if (now - progressed >= 3 * REPLAN || waypoint != null && ++retries > 2) {
				// A blocked approach gets a turn on either side, then let individual pathfinders try.
				looseUntil = now + RELEASE;
				destination = null;
				waypoint = null;
				retries = 0;
				return false;
			}
			planned = now;
			waypoint = next(level, middle, goal, retries);
			heading = Formations.yawTo(middle.position(), waypoint);
		}
		int shape = waypoint.distanceToSqr(end) <= 20 * 20 ? Formations.LINE : Formations.COLUMN;
		var places = Formations.places(band, shape, waypoint, heading);
		int ready = 0;
		for (int i = 0; i < band.size(); i++) {
			Mob m = band.get(i);
			if (Comrades.target(m) != null) {
				Comrades.stand(m);
			}
			Vec3 at = Formations.ground(level, places.get(i), waypoint);
			if (m.distanceToSqr(at) <= 4 || m.distanceToSqr(waypoint) <= 2 * 2) {
				ready++;
			}
			move(m, at);
		}
		if (ready > band.size() / 2) {
			waypoint = null;
			retries = 0;
		}
		return true;
	}

	/** Follow a bend in a real path instead of repeatedly picking the roof above the next straight waypoint. */
	private static Vec3 next(ServerLevel level, Mob scout, BlockPos goal, int retry) {
		Vec3 from = scout.position();
		Vec3 ahead = Formations.facing(Formations.yawTo(from, Vec3.atBottomCenterOf(goal)));
		Vec3 side = new Vec3(-ahead.z, 0, ahead.x);
		if (retry == 0) {
			var path = scout.getNavigation().createPath(goal, 2);
			if (path != null && !path.isDone()) {
				int index = Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + STEP);
				Vec3 node = Vec3.atBottomCenterOf(path.getNodePos(index));
				if (from.distanceToSqr(node) > 4 * 4) {
					return node;
				}
			}
		}
		Vec3 probe = retry == 0 ? from.add(ahead.scale(STEP)) : from.add(side.scale(retry == 1 ? STEP : -STEP));
		BlockPos feet = Formations.standable(level, BlockPos.containing(probe));
		return feet == null ? probe : Vec3.atBottomCenterOf(feet);
	}

	private void contact(ServerLevel level, List<Mob> band, Mob middle, LivingEntity foe, long now) {
		if (line == null) {
			line = middle.position();
			formed = now;
		}
		focus = foe.getUUID();
		float yaw = Formations.yawTo(line, foe.position());
		var places = Formations.places(band, Formations.LINE, line, yaw);
		int ready = 0;
		boolean pressed = false;
		// With just one marked enemy the outer files wait wide, then close from both sides.
		boolean flank = band.size() >= 3 && foe.distanceToSqr(line) > 6 * 6
			&& band.stream().map(Comrades::target).allMatch(t -> t == null || t == foe);
		Vec3 ahead = Formations.facing(yaw);
		Vec3 wing = new Vec3(-ahead.z, 0, ahead.x).scale(3);
		for (int i = 0; i < band.size(); i++) {
			Mob m = band.get(i);
			var place = places.get(i);
			if (flank && (i == 0 || i == band.size() - 1)) {
				Vec3 wide = place.at().add(i == 0 ? wing.scale(-1) : wing);
				place = new Formations.Place(wide, ahead, place.front());
			}
			Vec3 at = Formations.ground(level, place, line);
			if (m.distanceToSqr(at) <= 4) {
				ready++;
			}
			double distance = m.distanceToSqr(foe);
			if (distance <= 3 * 3) {
				// A lone scout defends itself without breaking the whole line.
				pressed |= foe.distanceToSqr(line) <= 5 * 5;
				support(m, foe);
				continue;
			}
			if (places.get(i).front() && distance <= Formations.SHIELD_RANGE * Formations.SHIELD_RANGE) {
				MobShields.snap(m, Formations.SHIELD_TICKS);
			}
			if (Comrades.ranged(m) && m.distanceToSqr(at) <= 4 && m.hasLineOfSight(foe)) {
				support(m, foe);
				continue;
			}
			if (Comrades.target(m) != null) {
				Comrades.stand(m);
			}
			move(m, at);
		}
		if (pressed || now - formed >= MAX_BRACE || now - formed >= BRACE && ready > band.size() / 2) {
			for (Mob m : band) {
				support(m, foe);
			}
			line = null;
			rushUntil = now + RUSH;
		}
	}

	private static void support(Mob m, LivingEntity foe) {
		if (Comrades.target(m) == foe || !m.canAttack(foe) || MohkneeBands.spares(m, foe)
			|| Comrades.side(m).equals(Comrades.side(foe)) || !m.hasLineOfSight(foe)) {
			return;
		}
		if (Raids.isRaider(m) && foe instanceof ServerPlayer player
			&& !Barbarians.prey(Raids.campOfRaider(m), player)) {
			return;
		}
		Comrades.aim(m, foe);
	}

	private static void move(Mob m, Vec3 at) {
		var nav = m.getNavigation();
		if (m.distanceToSqr(at) <= 1) {
			nav.stop();
		} else if (nav.isDone() || nav.getPath() == null || !nav.getPath().getTarget().equals(BlockPos.containing(at))) {
			nav.moveTo(at.x, at.y, at.z, Raids.MARCH_SPEED);
		}
	}
}
