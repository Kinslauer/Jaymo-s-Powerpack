package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.EarlyGuns;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.Worker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Mohknee's matchlock men (Andy's Mohknee pick mo-matchlock: "A line of straw hats, a slow match, and a lot of smoke"). The clans'
 * gunners ({@link EarlyGuns#issue}) after the same foe don't each fight their own fight:
 * <ul>
 * <li><b>The line</b>: those of one settlement near each other step into a row abreast, facing the foe, in their gun's band. One
 * with no footing or no clear shot at his place in it stays where he is.</li>
 * <li><b>The volley</b>: a loaded man holds his shot till the others are loaded and in their places, but never longer than
 * {@link #WAIT}; then all take aim (each with the usual warning glint) and fire together. They load standing in the line, not
 * behind cover, unless they're shot at. A man alone fires as any gunner does.</li>
 * <li><b>The match</b> smoulders at the gun while there's a foe, and each shot leaves a bank of smoke along the line.</li>
 * </ul>
 * Worked out afresh from the gunners every look, so nothing is kept for long and nothing is saved.
 */
public final class MatchlockLine {
	/** On a gunner who fights in a line: a clan's. */
	public static final String TAG = "jaymoskingdoms.matchlock";
	/** Men this near the first (blocks) stand in his line; this far apart in it; and this near his place a man is in it. */
	static final double SPAN = 16.0, SPACING = 1.6, IN_PLACE = 1.5;
	/** The line's distance from the foe (blocks): in the gun's band. A foe nearer than {@link #CLOSE} or past {@link #FAR} makes no line. */
	static final double LEAST = 13.0, MOST = 17.0, CLOSE = 8.0, FAR = 28.0;
	/** The longest (ticks) a loaded man waits for the others, how long the line has to take aim and fire, and how often it's dressed. */
	static final int WAIT = 60, OPEN = MobCombat.GUN_WINDUP + 10, DRESS = 40;
	/** How often a match smokes (ticks), and the puffs each shot of a line leaves hanging. */
	static final int SMOULDER = 20, BANK = 3;

	/** One foe's line: its men, since when one has been ready, until when they may fire, and when it's next dressed. */
	private static final class Line {
		final List<PathfinderMob> men = new ArrayList<>();
		long since = -1L, openUntil, dressAt;
	}

	/** By foe; those nobody fights any more are dropped every look. */
	private static final Map<LivingEntity, Line> LINES = new HashMap<>();

	private MatchlockLine() {
	}

	/** Nobody's line is left when a world closes. */
	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LINES.clear());
	}

	public static boolean is(LivingEntity mob) {
		return mob.entityTags().contains(TAG);
	}

	/** The gunners and when each is loaded ({@link EarlyGuns}), looked over: who stands with whom, and whether they fire. */
	public static void muster(Map<PathfinderMob, Long> gunners) {
		for (Line line : LINES.values()) {
			line.men.clear();
		}
		for (PathfinderMob man : gunners.keySet()) {
			if (!is(man) || !man.isAlive() || man.isRemoved() || Sidearms.drawn(man) || !EarlyGuns.holds(man) || Formations.inRanks(man)) {
				continue;
			}
			LivingEntity foe = Rulers.target(man);
			double d = foe == null || !foe.isAlive() || foe.level() != man.level() ? FAR + 1.0 : man.distanceTo(foe);
			if (d > FAR || WeaponSense.swordsFor(man, foe)) {
				continue;
			}
			if (man.level() instanceof ServerLevel level && (level.getGameTime() + man.getId()) % SMOULDER < EarlyGuns.CHECK) {
				Vec3 at = man.getEyePosition().add(man.getLookAngle().scale(0.5));
				level.sendParticles(ParticleTypes.SMOKE, at.x, at.y - 0.15, at.z, 1, 0.02, 0.02, 0.02, 0.0);
			}
			List<PathfinderMob> men = LINES.computeIfAbsent(foe, f -> new Line()).men;
			if (men.isEmpty() || with(men.getFirst(), man)) {
				men.add(man);
			}
		}
		LINES.values().removeIf(line -> line.men.isEmpty());
		LINES.forEach((foe, line) -> {
			if (line.men.size() > 1) {
				long now = foe.level().getGameTime();
				dress((ServerLevel)foe.level(), foe, line, now);
				call(line, gunners, now);
			} else {
				line.since = -1L;
			}
		});
	}

	private static boolean with(PathfinderMob first, PathfinderMob man) {
		return first.distanceToSqr(man) < SPAN * SPAN
			&& (!(first instanceof Worker a) || !(man instanceof Worker b) || a.factionId() == b.factionId());
	}

	/** Opens fire once every man of {@code line} who will be ready soon is. */
	private static void call(Line line, Map<PathfinderMob, Long> gunners, long now) {
		if (now < line.openUntil) {
			return;
		}
		boolean ready = false, soon = false;
		for (PathfinderMob man : line.men) {
			long loaded = gunners.getOrDefault(man, 0L);
			if (loaded <= now && RangedTactics.planOf(man) != RangedTactics.Plan.BAND) {
				ready = true;
			} else {
				soon |= loaded <= (line.since < 0L ? now : line.since) + WAIT;
			}
		}
		if (!ready) {
			line.since = -1L;
			return;
		}
		if (line.since < 0L) {
			line.since = now;
		}
		if (!soon || now - line.since >= WAIT) {
			line.openUntil = now + OPEN;
			line.since = -1L;
		}
	}

	/** {@code man}, loaded and with a clear shot at {@code foe}, holds it for the others of his line. */
	public static boolean waits(PathfinderMob man, LivingEntity foe) {
		Line line = is(man) ? LINES.get(foe) : null;
		return line != null && line.men.size() > 1 && line.men.contains(man) && man.level().getGameTime() >= line.openUntil;
	}

	/** Each man out of his place in {@code line} steps to it, if he can stand and shoot from there. */
	private static void dress(ServerLevel level, LivingEntity foe, Line line, long now) {
		if (now < line.dressAt) {
			return;
		}
		line.dressAt = now + DRESS;
		for (PathfinderMob man : line.men) {
			if (man.distanceTo(foe) < CLOSE) {
				return;
			}
		}
		List<Vec3> places = places(line.men, foe.position());
		for (int i = 0; i < places.size(); i++) {
			PathfinderMob man = line.men.get(i);
			Vec3 to = places.get(i);
			double dx = to.x - man.getX(), dz = to.z - man.getZ();
			if (man.isPassenger() || RangedTactics.active(man) || dx * dx + dz * dz < IN_PLACE * IN_PLACE) {
				continue;
			}
			BlockPos ground = RangedTactics.ground(level, to, man.getBlockY());
			if (ground != null && !WeaponSense.nearLava(level, ground)) {
				Vec3 spot = new Vec3(to.x, ground.getY(), to.z);
				if (RangedTactics.clear(level, man, spot, foe)) {
					RangedTactics.go(man, RangedTactics.Plan.BAND, spot);
				}
			}
		}
	}

	/** The places of {@code men} (put in their order along the row, so none crosses another) in a row facing {@code foe}. */
	static List<Vec3> places(List<? extends PathfinderMob> men, Vec3 foe) {
		Vec3 middle = Vec3.ZERO;
		for (PathfinderMob man : men) {
			middle = middle.add(man.position().scale(1.0 / men.size()));
		}
		Vec3 back = new Vec3(middle.x - foe.x, 0.0, middle.z - foe.z);
		double d = back.length();
		Vec3 away = d < 1.0E-3 ? new Vec3(0.0, 0.0, 1.0) : back.scale(1.0 / d), along = new Vec3(-away.z, 0.0, away.x);
		men.sort((a, b) -> Double.compare(a.position().dot(along), b.position().dot(along)));
		Vec3 centre = new Vec3(foe.x, middle.y, foe.z).add(away.scale(Math.clamp(d, LEAST, MOST)));
		List<Vec3> out = new ArrayList<>();
		for (int i = 0; i < men.size(); i++) {
			out.add(centre.add(along.scale((i - (men.size() - 1) / 2.0) * SPACING)));
		}
		return out;
	}

	/** {@code man} has fired at {@code foe}: his smoke hangs before the line. */
	public static void smoke(ServerLevel level, PathfinderMob man, @Nullable LivingEntity foe) {
		if (is(man) && foe != null) {
			Vec3 at = man.getEyePosition().add(foe.getEyePosition().subtract(man.getEyePosition()).normalize().scale(1.8));
			level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y - 0.2, at.z, BANK, 0.5, 0.2, 0.5, 0.004);
		}
	}
}
