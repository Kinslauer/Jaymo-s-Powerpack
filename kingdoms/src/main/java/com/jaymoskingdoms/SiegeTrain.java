package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Reaper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-14): "can we have warring kingdoms bring siege engines?" (after Siegeworks, whose art is all rights
 * reserved: our own engines, code and models). A realm's war party ({@link WarParties}) with soldiers enough brings a
 * siege train: a {@link Mangonel}, or from a realm rich enough to keep guns ({@link Muskets#ARM_TREASURY}) a field
 * {@link Cannon} and a {@link FieldMortar} beside it; a great war's party from such a realm brings all three. Each engine takes {@link #CREW} of the party's
 * soldiers, who push it behind the march ({@link Haul}), set it down short of the enemy's seat (a mangonel
 * {@link #MANGONEL_STANDOFF} off, to throw over the walls; a mortar {@link #MORTAR_STANDOFF} off, for the same; a gun
 * {@link #CANNON_STANDOFF} off, where it can see) and
 * work it through the siege, then push it home. Their shots break what they land on, the besieged's buildings
 * included (Andy: "nothing should be 'safe'"), and a mangonel with no foe in reach batters the seat itself. Kill its
 * crew and it stands silent where it was left; break it and it's gone. Engines aren't saved, as parties aren't.
 * <p>
 * (siege-war-trains; Andy, 2026-12-18) A great war's party brings a {@link Trebuchet} as well, carried in parts behind
 * the march and put up {@link #TREBUCHET_STANDOFF} short of the seat by its crew, who then work it as a player's crew
 * would ({@link SiegeEngine}): their own stones, at the foe in reach, else at the seat.
 */
public final class SiegeTrain {
	/** Soldiers pushing each engine, and how many the party keeps marching beside them. */
	public static final int CREW = 2, MARCHERS_KEPT = 3;
	/** A realm brings siege engines only with at least this in its treasury at the muster (emeralds; see {@link Sappers#KEG_TREASURY}). */
	static final long ENGINE_TREASURY = 400L;
	/** How far short of the enemy's seat each engine is set down (blocks). */
	public static final double MANGONEL_STANDOFF = 34.0, CANNON_STANDOFF = 20.0, MORTAR_STANDOFF = 28.0;
	/** (siege-war-trains) A trebuchet is put up this far off: beyond a bow's reach, well within its own. */
	static final double TREBUCHET_STANDOFF = 48.0;
	/** (siege-war-ram) A covered ram is pushed on the march to this near the seat, then its rammers take it to the gate. */
	static final double RAM_STANDOFF = 16.0;
	/**
	 * (siege-war-mantlets) A realm that brings engines sends up to this many mantlets, each with this many of its archers,
	 * pushed on the march to the far stand and in each wave up to the near one, a bowshot from the seat's walls.
	 */
	static final int MANTLETS = 2, MANTLET_ARCHERS = 2;
	static final double MANTLET_FAR = 36.0, MANTLET_NEAR = 18.0;
	/** Where engines muster: this far behind the soldiers, this far apart. */
	static final double MUSTER_BEHIND = 4.0, MUSTER_APART = 4.0;
	/** Its crew push from this far behind its middle, this far to either side (blocks); set down, they keep within this of it. */
	public static final double PUSH_BEHIND = 1.9, PUSH_ASIDE = 0.7;
	static final int CREW_KEEP = 4;
	/** An engine looks this far up and down for its mark (blocks). */
	static final double MARK_HEIGHT = 24.0;

	/** Every soldier crewing an engine now. In memory, as the parties are. */
	private static final Set<UUID> CREWS = new HashSet<>();

	private SiegeTrain() {
	}

	/** {@code mob} crews a party's engine. */
	static boolean crew(Entity mob) {
		return CREWS.contains(mob.getUUID());
	}

	static @Nullable Haul haul(@Nullable Entity engine) {
		return engine instanceof Mangonel m ? m.haul : engine instanceof Cannon c ? c.haul : engine instanceof FieldMortar f ? f.haul
			: engine instanceof SiegeEngine s ? s.haul : null;
	}

	// ---- mustering ---------------------------------------------------------------------------------------------------

	/** {@code party}'s engines, set down behind its soldiers at {@code muster} with their crews. */
	static void muster(ServerLevel level, WarParties.Party party, Faction from, BlockPos goal, BlockPos muster, boolean great) {
		if (!from.type().isRealm() || from.treasury() < ENGINE_TREASURY) {
			return;
		}
		List<PathfinderMob> hands = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && !m.isPassenger() && !m.entityTags().contains(WarParties.CASTER_TAG)) {
				hands.add(m);
			}
		}
		boolean guns = Muskets.afford(from, Muskets.ARM_TREASURY);
		// 'c' a field gun, 'm' a mangonel, 'o' a mortar: guns bring a mortar beside them
		// (siege-war-trains) a great war's brings a trebuchet too, carried in parts and put up before the walls
		char[] train = guns && great ? new char[] {'c', 'm', 'o', 't'} : guns ? new char[] {'c', 'o'} : great ? new char[] {'m', 't'} : new char[] {'m'};
		double dx = muster.getX() - goal.getX(), dz = muster.getZ() - goal.getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		float yaw = (float) (Mth.atan2(dx, -dz) * Mth.RAD_TO_DEG);
		for (int i = 0; i < train.length; i++) {
			if (hands.size() < CREW || party.soldiers.size() - party.crew.size() - CREW < MARCHERS_KEPT) {
				return;
			}
			// (the third behind the first two, the fourth behind it)
			double side = i >= 2 ? 0.0 : (i == 0 ? 1.0 : -1.0) * MUSTER_APART, behind = MUSTER_BEHIND * Math.max(1, i);
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(
				muster.getX() + dx / len * behind - dz / len * side, muster.getY(), muster.getZ() + dz / len * behind + dx / len * side));
			if (!level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) {
				continue;
			}
			Entity engine;
			if (train[i] == 'c') {
				Cannon c = Cannon.place(level, from, at, yaw);
				c.haul = new Haul();
				engine = c;
			} else if (train[i] == 't') {
				Trebuchet t = new Trebuchet(Trebuchet.TYPE, level);
				t.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				t.setDown(null);
				t.haul = new Haul();
				level.addFreshEntity(t);
				engine = t;
			} else if (train[i] == 'o') {
				FieldMortar f = new FieldMortar(FieldMortar.TYPE, level);
				f.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				level.addFreshEntity(f);
				engine = f;
			} else {
				Mangonel m = new Mangonel(Mangonel.TYPE, level);
				m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				level.addFreshEntity(m);
				engine = m;
			}
			Haul haul = haul(engine);
			for (int n = 0; n < CREW; n++) {
				PathfinderMob hand = hands.removeLast();
				haul.crew.add(hand.getUUID());
				party.crew.add(hand.getUUID());
				CREWS.add(hand.getUUID());
			}
			party.engines.add(engine.getUUID());
		}
	}

	/**
	 * (siege-war-mantlets) Beside the train, up to {@link #MANTLETS} mantlets set down at {@code muster} before its
	 * soldiers, each with {@link #MANTLET_ARCHERS} of the party's archers to push it and shoot from behind it.
	 */
	static void mantlets(ServerLevel level, WarParties.Party party, Faction from, BlockPos goal, BlockPos muster) {
		if (!from.type().isRealm() || from.treasury() < ENGINE_TREASURY) {
			return;
		}
		List<PathfinderMob> archers = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && m instanceof Worker w && w.role() == Folk.ARCHER && !party.crew.contains(id)
				&& !m.isPassenger() && !m.entityTags().contains(WarParties.CASTER_TAG)) {
				archers.add(m);
			}
		}
		double dx = goal.getX() - muster.getX(), dz = goal.getZ() - muster.getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
		for (int i = 0; i < MANTLETS; i++) {
			if (archers.isEmpty() || party.soldiers.size() - party.crew.size() - 1 < MARCHERS_KEPT) {
				return;
			}
			// (side by side, a little ahead of where the soldiers muster)
			double side = (i == 0 ? 1.0 : -1.0) * MUSTER_APART;
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(
				muster.getX() + dx / len * MUSTER_BEHIND - dz / len * side, muster.getY(), muster.getZ() + dz / len * MUSTER_BEHIND + dx / len * side));
			if (!level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) {
				continue;
			}
			Mantlet mantlet = new Mantlet(Mantlet.TYPE, level);
			mantlet.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			mantlet.forWar();
			level.addFreshEntity(mantlet);
			for (int n = 0; n < MANTLET_ARCHERS && !archers.isEmpty() && party.soldiers.size() - party.crew.size() - 1 >= MARCHERS_KEPT; n++) {
				enlist(party, mantlet.haul, archers.removeLast());
			}
			party.engines.add(mantlet.getUUID());
		}
	}

	// ---- driving -----------------------------------------------------------------------------------------------------

	/**
	 * Each of {@code party}'s engines pushed on toward the siege before {@code target} (or home, with none), or worked where
	 * it's set down; (am-sieges) silent in a lull, its crew stood off it.
	 */
	static void drive(ServerLevel level, WarParties.Party party, @Nullable Faction from, @Nullable BlockPos target) {
		boolean home = party.phase == WarParties.Phase.RETURN || target == null;
		for (UUID id : List.copyOf(party.engines)) {
			Entity engine = level.getEntity(id);
			Haul haul = haul(engine);
			if (haul == null || engine.isRemoved()) {
				// broken, or its land unloaded: its crew fight on with the rest
				party.engines.remove(id);
				continue;
			}
			List<PathfinderMob> crew = haul.crew(level);
			if (crew.isEmpty()) {
				if (home) {
					// its crew gone home out of sight: so is it
					party.engines.remove(id);
					poof(level, engine);
				}
				continue;
			}
			// (walled-city pick s1) before a city wall, they batter the stretch of it the party has made its front
			BlockPos goal = home ? from == null ? null : from.seat() : target == null ? null : CitySieges.engineGoal(party, target);
			haul.quiet = !home && party.lull;
			if (engine instanceof CoveredRam && !home && party.phase == WarParties.Phase.SIEGE) {
				// (siege-war-ram) at the siege its rammers take it to the gate (Sappers#drive)
				continue;
			}
			if (engine instanceof SiegeTower && !home && party.phase == WarParties.Phase.SIEGE) {
				// (siege-war-escalade) at the siege it's taken to the wall (Escalade#drive)
				continue;
			}
			if (engine instanceof Mantlet && haul.quiet) {
				// (siege-war-mantlets) a lull: it's left where the wave left it
				haul.to = null;
				continue;
			}
			if (goal == null) {
				haul.to = null;
				continue;
			}
			double standoff = home ? WarParties.HOME_REACH : engine instanceof Mantlet ? party.phase == WarParties.Phase.SIEGE ? MANTLET_NEAR : MANTLET_FAR
				: engine instanceof SiegeTower ? Escalade.TOWER_STANDOFF : engine instanceof CoveredRam ? RAM_STANDOFF : engine instanceof Cannon ? CANNON_STANDOFF
				: engine instanceof FieldMortar ? MORTAR_STANDOFF : engine instanceof SiegeEngine ? TREBUCHET_STANDOFF : MANGONEL_STANDOFF;
			double dx = goal.getX() + 0.5 - engine.getX(), dz = goal.getZ() + 0.5 - engine.getZ();
			double far = Math.sqrt(dx * dx + dz * dz);
			if (far <= standoff) {
				haul.to = null;
				if (engine instanceof Mangonel m) {
					m.seat = home ? null : goal;
				} else if (engine instanceof FieldMortar f) {
					f.seat = home ? null : goal;
				} else if (engine instanceof SiegeEngine e) {
					e.warSeat = home ? null : goal;
				}
				if (haul.quiet) {
					// (the lull: the gun left unmanned)
					engine.ejectPassengers();
				} else if (engine instanceof Mantlet && !home) {
					// (siege-war-mantlets) its archers keep behind it, from the seat, and shoot over it
					push(engine, crew, new Vec3(goal.getX() + 0.5, engine.getY(), goal.getZ() + 0.5));
				} else if (!home) {
					work(engine, crew);
				}
				continue;
			}
			haul.to = new Vec3(goal.getX() + 0.5, engine.getY(), goal.getZ() + 0.5);
			push(engine, crew, haul.to);
			if (engine instanceof Mangonel m) {
				m.seat = null;
			} else if (engine instanceof FieldMortar f) {
				f.seat = null;
			} else if (engine instanceof SiegeEngine e) {
				e.warSeat = null;
			}
			engine.ejectPassengers();
		}
	}

	/** {@code engine}'s crew put behind it, to push it on toward {@code to}. */
	static void push(Entity engine, List<PathfinderMob> crew, Vec3 to) {
		double dx = to.x - engine.getX(), dz = to.z - engine.getZ();
		double far = Math.max(0.01, Math.sqrt(dx * dx + dz * dz));
		for (int i = 0; i < crew.size(); i++) {
			PathfinderMob hand = crew.get(i);
			hand.setHomeTo(engine.blockPosition(), CREW_KEEP);
			if (Rulers.target(hand) != null) {
				continue;
			}
			double side = (i % 2 == 0 ? 1.0 : -1.0) * PUSH_ASIDE;
			double x = engine.getX() - dx / far * PUSH_BEHIND - dz / far * side, z = engine.getZ() - dz / far * PUSH_BEHIND + dx / far * side;
			if (hand.distanceToSqr(x, engine.getY(), z) > 1.0) {
				hand.getNavigation().moveTo(x, engine.getY(), z, WarParties.MARCH_SPEED);
			}
		}
	}

	/** (siege-war-ram) {@code hand} enlisted in {@code party}'s crews, on {@code haul}'s. */
	static void enlist(WarParties.Party party, Haul haul, PathfinderMob hand) {
		haul.crew.add(hand.getUUID());
		party.crew.add(hand.getUUID());
		CREWS.add(hand.getUUID());
	}

	/** (field battles) {@code hand} on {@code haul}'s crew, for a battle's engine ({@link FieldBattles}). */
	static void crewField(Haul haul, PathfinderMob hand) {
		haul.crew.add(hand.getUUID());
		CREWS.add(hand.getUUID());
	}

	/** (field battles) {@code id} no longer crews an engine. */
	static void release(UUID id) {
		CREWS.remove(id);
	}

	/** Set down: its crew keep by it, and a gun's first hand sits to it (a mangonel's works it standing: {@link Mangonel#tick}). */
	static void work(Entity engine, List<PathfinderMob> crew) {
		for (PathfinderMob hand : crew) {
			hand.setHomeTo(engine.blockPosition(), CREW_KEEP);
		}
		PathfinderMob first = crew.getFirst();
		if (engine instanceof Cannon && engine.getPassengers().isEmpty() && !first.isPassenger() && first.distanceToSqr(engine) < Haul.PUSH_REACH * Haul.PUSH_REACH) {
			first.startRiding(engine);
		}
	}

	/** {@code mob} is pushing an engine of {@code party}'s along now (so the party walks him, not his own mind). */
	static boolean pushing(ServerLevel level, WarParties.Party party, PathfinderMob mob) {
		Haul haul = serving(level, party, mob);
		return haul != null && haul.to != null;
	}

	/** The engine of {@code party}'s that {@code mob} crews, while it still stands; else null (he marches with the rest). */
	static @Nullable Haul serving(ServerLevel level, WarParties.Party party, PathfinderMob mob) {
		if (!party.crew.contains(mob.getUUID())) {
			return null;
		}
		for (UUID id : party.engines) {
			Haul haul = haul(level.getEntity(id));
			if (haul != null && haul.crew.contains(mob.getUUID())) {
				return haul;
			}
		}
		return null;
	}

	/** {@code party} is over. Its engines go with it if {@code gone} (it went home); else they stand where they were left. */
	static void end(ServerLevel level, WarParties.Party party, boolean gone) {
		CREWS.removeAll(party.crew);
		party.crew.clear();
		if (gone) {
			for (UUID id : party.engines) {
				Entity engine = level.getEntity(id);
				if (engine != null) {
					poof(level, engine);
				}
			}
		}
		party.engines.clear();
	}

	private static void poof(ServerLevel level, Entity engine) {
		if (engine instanceof FieldMortar mortar && mortar.taken() || engine instanceof SiegeEngine s && s.haul == null) {
			// (siege-mangonel) a player took it when its crew fell: it's theirs now
			return;
		}
		level.sendParticles(ParticleTypes.POOF, engine.getX(), engine.getY() + 1.0, engine.getZ(), 12, 0.6, 0.6, 0.6, 0.02);
		engine.ejectPassengers();
		engine.discard();
	}

	static void clear() {
		CREWS.clear();
	}

	// ---- marks and harm ----------------------------------------------------------------------------------------------

	/**
	 * What an engine at {@code from} worked by {@code operator} shoots at: his own foe if it's between {@code near} and
	 * {@code far} blocks off, else the nearest enemy fighter (a guard or archer of a realm his is at war with, or a
	 * player his realm counts a foe) in that band; or null.
	 */
	static @Nullable LivingEntity mark(ServerLevel level, PathfinderMob operator, Vec3 from, double near, double far) {
		if (FieldBattles.crewman(operator)) {
			// (field battles) a battle's engine: at what its kind is for, never into a mixed melee
			return FieldBattles.engineMark(level, operator, from, near, far);
		}
		LivingEntity foe = Rulers.target(operator);
		if (foe != null && foe.isAlive() && inBand(from, foe, near, far)) {
			return foe;
		}
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(far, MARK_HEIGHT, far),
			e -> e.isAlive() && !e.isSpectator() && inBand(from, e, near, far))) {
			boolean fighter = operator instanceof com.jaymoskingdoms.reaped.Reaped ? e instanceof Player || e instanceof Worker
				: e instanceof Player ? McaCompat.foe(operator, e) : e instanceof Worker w && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER);
			double d = e.distanceToSqr(from);
			if (fighter && d < bestD && harms(operator, e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	private static boolean inBand(Vec3 from, Entity e, double near, double far) {
		double dx = e.getX() - from.x, dz = e.getZ() - from.z;
		double flat = dx * dx + dz * dz;
		return flat >= near * near && flat <= far * far;
	}

	/**
	 * Whether a siege engine's shot, worked by {@code thrower}, may hurt {@code victim}: monsters, the fighters and folk
	 * of a realm his is at war with, and players not sworn to his own; never his own realm's people, nor a town's
	 * ordinary villagers and golems.
	 */
	static boolean harms(PathfinderMob thrower, LivingEntity victim) {
		if (thrower instanceof com.jaymoskingdoms.reaped.Reaped) {
			// the Reaper's host's engine (ReapedHost): everyone but the host and the Reaper's keepers
			return victim != thrower && !(victim instanceof com.jaymoskingdoms.reaped.Reaped)
				&& !(victim instanceof Player p && (p.isCreative() || p.isSpectator() || Reaper.has(p)));
		}
		if (victim == thrower || !(thrower instanceof Worker w) || !(thrower.level() instanceof ServerLevel level)) {
			return false;
		}
		if (victim instanceof Player p) {
			Faction theirs = Factions.of(level.getServer(), p.getUUID());
			return !p.isCreative() && !p.isSpectator() && (theirs == null || theirs.id() != w.factionId());
		}
		if (victim instanceof Worker o) {
			return o.factionId() != w.factionId()
				&& (McaCompat.foe(thrower, victim) || thrower instanceof Folk a && victim instanceof Folk b && !a.sameSide(b));
		}
		return victim instanceof Enemy;
	}

	/** Client side: how far {@code engine} rolled forward since it stood at {@code was} (blocks). */
	static float rolled(Entity engine, Vec3 was) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, engine.getYRot());
		return (float) ((engine.getX() - was.x) * forward.x + (engine.getZ() - was.z) * forward.z);
	}
}
