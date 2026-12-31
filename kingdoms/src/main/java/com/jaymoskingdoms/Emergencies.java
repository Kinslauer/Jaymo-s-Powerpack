package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.SoundRay;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01), in a village on fire with skeletons cutting people down: "Everyone's priorities in the video are
 * messed up, they arent running with any sort of urgency, the village is flaming, and someone is being attacked, there
 * are several monsters, and someone offers me a wrestle. these NPCS need to act primarily out of self preservation, or
 * their family if they have one, guards prioritize defending the people, or themselves still depending on their temper."
 * <p>
 * The one place that says whether there's danger about: a monster or anything that has just hurt someone
 * ({@link Frights#frightful}), a fire the town is answering ({@link Firefighting#watched}), or people running scared. While
 * there is, nobody comes over to the player with gossip, a toll, a bout or a gift ({@link Approaches}), passes remarks on
 * their smell ({@link Stench}) or stops to chat when spoken to ({@link TalkBusy}).
 * <p>
 * And it's where the urgency is kept: whoever is running for their life, to a fire or with a child wants to sprint
 * ({@link #hurry}) until it's over; {@link NpcStamina} runs the sprint, as long as their stamina lasts.
 * <p>
 * <b>Guards by temper.</b> Most guards put the people first ({@link #defendsPeople}): a monster at a villager or a player
 * is as pressing to them as one at their own throat (MCA's guards through {@code McaGuardFoesMixin}, the realms' folk
 * turned on it here, {@link #defend}). The timid, the gloomy, the greedy and the spiteful look to themselves first
 * ({@link #selfFirst}): they fight a monster that's after them or right on them ({@link #SELF_RANGE}), and leave the rest,
 * save one eating someone downed alive ({@link #eatingSomeone}): every guard steps in for that (Andy, 2026-12-11). A
 * self-first guard who won't step in doesn't stand there watching either: it gets well clear ({@link #standingAside}).
 */
public final class Emergencies {
	/** Danger this near (blocks) puts a stop to idle talk; a fire this near too. */
	static final double NEAR = 24.0, FIRE_NEAR = 20.0;
	/** How long (ticks) the answer for one spot is kept, and how big a spot is (blocks, as a shift: 2, so a wall between is told). */
	static final int KEEP = 10, CELL_SHIFT = 1;
	/**
	 * Andy (2026-12-04, the body-drag picks, q12), after the Queen of Caelmarch stood telling him to run from nothing: "only a
	 * monster they can see, or one hunting someone close by, counts; not one under the ground or behind walls, and not one
	 * lying down knitting". A monster counts if it's in sight from the spot ({@link #seen}: from eye height, through nothing
	 * solid) or it's after someone within this many blocks of it and the hunt is heard there, as far as the blocks between let
	 * it through ({@link SoundRay}; Andy, 2026-12-25: the ground over a cellar keeps it out).
	 */
	static final double HUNTING_NEAR = 16.0;
	/** Eye height above the spot looked from (blocks). */
	static final double EYE = 1.5;
	/** How long (ticks) one hurry lasts unless it is renewed. */
	static final int HURRY_TICKS = 40;
	/** A self-first guard fights a monster this near (blocks) even if it isn't after them; a guard looks this far for one at the people. */
	static final double SELF_RANGE = 8.0, DEFEND_RANGE = 24.0, GUARDS_NEAR = 64.0;
	/** How keen an MCA guard is on a monster at the people: as keen as on one at itself (MCA's 9). */
	static final int DEFEND_PRIORITY = 9;
	/**
	 * Andy (2026-12-11), a guard looking on while a grave gnawer ate a downed ally: a monster eating one of the downed alive
	 * (Powers' eaters of the downed, which have no target while they do) is at them too. The downed it may be eating are
	 * looked for this far round it (blocks), and it counts while it went for them or tore at them this lately (ticks).
	 */
	static final double EATING_NEAR = 16.0;
	static final int EATING_LATELY = 40;

	/** What a monster was found eating alive, and the game time it was looked at (looked at once a tick at most). */
	private record Eating(long at, @Nullable LivingEntity body) {
	}

	private static final Map<Mob, Eating> EATING = new WeakHashMap<>();
	/**
	 * Andy (2026-12-11): "if they dont step in, they get far away because sitting there and watching is unjustifiable". How
	 * far a {@link #selfFirst} guard sees a fight at the people it stays out of (blocks), how often it looks (ticks), how long it
	 * keeps clear after it last saw one (ticks), and how far it goes (blocks).
	 */
	static final double ASIDE_RANGE = 24.0;
	static final int ASIDE_EVERY = 10, ASIDE_RUN = 24;
	static final long ASIDE_TICKS = 200L;

	/** When a guard last looked ({@code checked}), the fight it keeps clear of ({@code from}, null for none) and until when. */
	private record Aside(long checked, @Nullable Vec3 from, long until) {
	}

	private static final Map<LivingEntity, Aside> ASIDE = new WeakHashMap<>();

	private record Seen(long at, boolean danger) {
	}

	private static final Map<Long, Seen> SEEN = new HashMap<>();
	/** Who is hurrying, until when (game time). */
	private static final Map<UUID, Long> HURRYING = new HashMap<>();

	private Emergencies() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Emergencies::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEEN.clear();
			HURRYING.clear();
			EATING.clear();
			ASIDE.clear();
		});
	}

	/** {@code e} is in danger, or close to it: running scared, answering a fire, or near a monster or a fire. */
	static boolean in(Entity e) {
		if (!(e.level() instanceof ServerLevel level)) {
			return false;
		}
		if (Frights.scared(e.getUUID()) || FireAlarm.alarmed(e) || e instanceof Villager v && McaCompat.panicking(v)) {
			return true;
		}
		return near(level, e.position());
	}

	/**
	 * (Andy's pick f2, 2026-12-17) Real danger in sight of {@code e}: a monster loose that it can see or that hunts someone
	 * near it where it can hear the hunt ({@link #dangerous}), or a fire the town is answering; the nearest, or null. People
	 * running scared don't count, nor anyone downed, tied, a pet, or {@code e}'s own panic: only what is there to be seen.
	 */
	static @Nullable Vec3 threatSeen(Entity e) {
		if (!(e.level() instanceof ServerLevel level)) {
			return null;
		}
		Vec3 at = e.position();
		for (BlockPos fire : Firefighting.watched()) {
			if (fire.distToCenterSqr(at) < FIRE_NEAR * FIRE_NEAR) {
				return Vec3.atCenterOf(fire);
			}
		}
		Vec3 eye = at.add(0.0, EYE, 0.0);
		LivingEntity nearest = null;
		for (LivingEntity x : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(NEAR),
			x -> x != e && x.isAlive() && !(x instanceof Villager v && (Frights.scared(v.getUUID()) || McaCompat.panicking(v))) && x.distanceToSqr(at) < NEAR * NEAR && dangerous(level, x, at, eye))) {
			if (nearest == null || x.distanceToSqr(at) < nearest.distanceToSqr(at)) {
				nearest = x;
			}
		}
		return nearest == null ? null : nearest.position();
	}

	/** There's danger within {@link #NEAR} of {@code at} (looked at once for every spot of 2 blocks, every {@link #KEEP} ticks). */
	static boolean near(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		BlockPos p = BlockPos.containing(at);
		long key = BlockPos.asLong(p.getX() >> CELL_SHIFT, p.getY() >> CELL_SHIFT, p.getZ() >> CELL_SHIFT) * 31L + level.dimension().hashCode();
		Seen seen = SEEN.get(key);
		if (seen != null && now - seen.at() < KEEP && now >= seen.at()) {
			return seen.danger();
		}
		boolean danger = look(level, at);
		SEEN.put(key, new Seen(now, danger));
		return danger;
	}

	private static boolean look(ServerLevel level, Vec3 at) {
		for (BlockPos fire : Firefighting.watched()) {
			if (fire.distToCenterSqr(at) < FIRE_NEAR * FIRE_NEAR) {
				return true;
			}
		}
		AABB box = new AABB(at, at).inflate(NEAR);
		Vec3 eye = at.add(0.0, EYE, 0.0);
		return !level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e.distanceToSqr(at) < NEAR * NEAR && dangerous(level, e, at, eye)).isEmpty();
	}

	/**
	 * A monster loose (not a pet, not down, not in chains, not lying knitting its bones) that's in sight of {@code eye} or
	 * hunting someone near {@code at}; or someone in sight running scared from one.
	 */
	private static boolean dangerous(ServerLevel level, LivingEntity e, Vec3 at, Vec3 eye) {
		if (e instanceof Villager v && (Frights.scared(v.getUUID()) || McaCompat.panicking(v))) {
			return seen(level, eye, e);
		}
		if (!(e instanceof Mob m) || m instanceof OwnableEntity o && o.getOwnerReference() != null || Downed.isDowned(m) || Captives.bound(m)
			|| Frights.knitting(m) || !Frights.frightful(m)) {
			return false;
		}
		LivingEntity prey = Comrades.target(m);
		if (prey == null) {
			// (a Hollow keeps its foe to itself: HollowCaptains#foeOf)
			prey = HollowCaptains.foeOf(m);
		}
		if (prey == null) {
			prey = eating(m);
		}
		if (seen(level, eye, m)) {
			return true;
		}
		// (Andy, 2026-12-25: "are they detecting things underground? ... they need to keep a realistic sightline to react to")
		// one hunting someone close by counts unseen only if the hunt is heard here, through what's between: not through the
		// ground over a cellar, nor a street away through stone walls
		return prey != null && prey.isAlive() && prey.distanceToSqr(at) < HUNTING_NEAR * HUNTING_NEAR
			&& HUNTING_NEAR * SoundRay.through(level, m.getEyePosition(), eye) - m.getEyePosition().distanceTo(eye) >= Hearing.FAINTEST;
	}

	/** Nothing solid between {@code eye} and {@code e}'s eyes (or its middle): the ground, a wall, a trunk. */
	private static boolean seen(ServerLevel level, Vec3 eye, LivingEntity e) {
		return clear(level, eye, e.getEyePosition()) || clear(level, eye, e.position().add(0.0, e.getBbHeight() * 0.5, 0.0));
	}

	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}

	/**
	 * {@code v} hurries for the next {@link #HURRY_TICKS} (renewed by calling again): running for its life, to a fire, with a child. It
	 * sprints while its stamina lasts ({@link NpcStamina}).
	 */
	static void hurry(Villager v) {
		if (v.isPassenger() || v.isSleeping() || Downed.isDowned(v)) {
			return;
		}
		HURRYING.put(v.getUUID(), v.level().getGameTime() + HURRY_TICKS);
	}

	/** Whether {@code e} is hurrying ({@link #hurry}). */
	public static boolean hurrying(Entity e) {
		Long until = HURRYING.get(e.getUUID());
		return until != null && until > e.level().getGameTime();
	}

	// ---- guards ------------------------------------------------------------------------------------------------------

	/** A guard who looks to themselves before the people: the timid, the gloomy, the greedy, the spiteful. */
	public static boolean selfFirst(LivingEntity guard) {
		Temperaments.Temperament t = Temperaments.of(guard);
		return t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.GREEDY
			|| t == Temperaments.Temperament.SPITEFUL;
	}

	/** A guard who puts the people first (everyone not {@link #selfFirst}). */
	public static boolean defendsPeople(LivingEntity guard) {
		return !selfFirst(guard);
	}

	/** A monster (not a person: a war's or a camp's people are the realms' business) that frightens folk. */
	private static boolean monster(LivingEntity e) {
		// (a Hollow in a villager's body is a monster: hit-back pick a3)
		return e instanceof Mob m && (HollowCaptains.is(m) || !(m instanceof Folk) && !(m instanceof net.minecraft.world.entity.npc.villager.AbstractVillager))
			&& Frights.frightful(m);
	}

	/** {@code foe} is a monster going for a person other than {@code guard}. */
	static boolean atPeople(LivingEntity guard, LivingEntity foe) {
		if (!monster(foe)) {
			return false;
		}
		LivingEntity prey = ((Mob) foe).getTarget();
		if (prey == null) {
			prey = HollowCaptains.foeOf(foe);
		}
		if (prey == null) {
			prey = eating((Mob) foe);
		}
		return prey != null && prey != guard && prey.isAlive() && Bloodshed.person(prey);
	}

	/**
	 * The downed person {@code m} is eating alive, or going to (Powers' eaters of the downed: {@link PowersCompat#toreAt}),
	 * or null. Such an eater has no target, so without this nobody would take it for a monster at the people.
	 */
	static @Nullable LivingEntity eating(Mob m) {
		if (!(m.level() instanceof ServerLevel level) || !PowersCompat.eatersOfTheDowned()) {
			return null;
		}
		long now = level.getGameTime();
		Eating was = EATING.get(m);
		if (was != null && was.at() == now) {
			return was.body();
		}
		LivingEntity found = null;
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(EATING_NEAR),
			e -> e != m && e.isAlive() && Downed.isDowned(e) && Bloodshed.person(e))) {
			if (PowersCompat.toreAt(m, body, EATING_LATELY)) {
				found = body;
				break;
			}
		}
		EATING.put(m, new Eating(now, found));
		return found;
	}

	/**
	 * {@code foe} is a monster eating someone downed alive (not {@code guard}). Andy (2026-12-11), after a guard watched an ally
	 * get devoured: "Yes, them too", so the {@link #selfFirst} guards step in for this as well.
	 */
	static boolean eatingSomeone(LivingEntity guard, LivingEntity foe) {
		if (!monster(foe)) {
			return false;
		}
		LivingEntity body = eating((Mob) foe);
		return body != null && body != guard;
	}

	/**
	 * Whether {@code guard} goes for monster {@code foe} at all: a {@link #selfFirst} guard only for one after them, that hurt
	 * them, right on them, or eating someone alive.
	 */
	public static boolean engages(LivingEntity guard, LivingEntity foe) {
		if (!selfFirst(guard) || !monster(foe)) {
			return true;
		}
		return ((Mob) foe).getTarget() == guard || guard.getLastHurtByMob() == foe || foe.distanceToSqr(guard) < SELF_RANGE * SELF_RANGE
			|| eatingSomeone(guard, foe);
	}

	/**
	 * Where the fight is that {@code guard}, a {@link #selfFirst} guard or archer not in a fight of its own, stays out of (a
	 * monster it can see at the people that it won't go for: {@link #engages}), so it gets well clear of it rather than stand
	 * by; kept {@link #ASIDE_TICKS} after it last saw one. Null if it isn't standing aside. MCA's guards run as frightened
	 * villagers do ({@link Frights#standsFirm}); the realms' folk guards with {@link AsideGoal}.
	 */
	public static @Nullable Vec3 standingAside(LivingEntity guard) {
		if (!(guard.level() instanceof ServerLevel level) || !Downed.isGuard(guard) || !selfFirst(guard) || Downed.isDowned(guard)) {
			return null;
		}
		if (guard instanceof Mob g && g.getTarget() != null && g.getTarget().isAlive()
			|| guard.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			// (in a fight of its own: not standing by)
			ASIDE.remove(guard);
			return null;
		}
		long now = level.getGameTime();
		Aside was = ASIDE.get(guard);
		if (was != null && now >= was.checked() && now - was.checked() < ASIDE_EVERY) {
			return was.until() >= now ? was.from() : null;
		}
		Mob near = null;
		double best = ASIDE_RANGE * ASIDE_RANGE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(ASIDE_RANGE),
			m -> m.isAlive() && !Downed.isDowned(m) && !CampBeasts.spares(guard, m) && atPeople(guard, m) && !engages(guard, m))) {
			double d = m.distanceToSqr(guard);
			if (d < best && guard.hasLineOfSight(m)) {
				best = d;
				near = m;
			}
		}
		boolean kept = was != null && was.until() >= now && was.from() != null;
		Vec3 from = near != null ? near.position() : kept ? was.from() : null;
		long until = near != null ? now + ASIDE_TICKS : kept ? was.until() : -1L;
		ASIDE.put(guard, new Aside(now, from, until));
		return from;
	}

	/** A realms' folk guard standing aside ({@link #standingAside}) gets well clear of the fight. */
	static final class AsideGoal extends Goal {
		private final PathfinderMob mob;
		private final double speed;
		private @Nullable Path path;

		AsideGoal(PathfinderMob mob, double speed) {
			this.mob = mob;
			this.speed = speed;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Vec3 from = standingAside(this.mob);
			if (from == null || from.distanceToSqr(this.mob.position()) > ASIDE_RUN * ASIDE_RUN) {
				return false;
			}
			Vec3 to = DefaultRandomPos.getPosAway(this.mob, ASIDE_RUN, 7, from);
			if (to == null || to.distanceToSqr(from) < this.mob.distanceToSqr(from)) {
				return false;
			}
			this.path = this.mob.getNavigation().createPath(BlockPos.containing(to), 0);
			return this.path != null;
		}

		@Override
		public boolean canContinueToUse() {
			return !this.mob.getNavigation().isDone() && standingAside(this.mob) != null;
		}

		@Override
		public void start() {
			this.mob.getNavigation().moveTo(this.path, this.speed);
		}

		@Override
		public void stop() {
			this.path = null;
			this.mob.getNavigation().stop();
		}
	}

	/** An MCA guard's keenness on {@code foe} ({@code priority}, MCA's, -1 for none), by the guard's temper. */
	public static int guardPriority(LivingEntity guard, LivingEntity foe, int priority) {
		// MCA's guards only know the vanilla monsters on its list (its "guards target monsters" is off), so a modded one
		// going for someone (a grave gnawer, a ghoul) gets nothing from MCA: one loose at the people is taken up all the same
		boolean defends = defendsPeople(guard) ? atPeople(guard, foe) : eatingSomeone(guard, foe);
		if (priority < 0 && (!defends || foe instanceof OwnableEntity o && o.getOwnerReference() != null)) {
			return priority;
		}
		if (!engages(guard, foe)) {
			return -1;
		}
		return defends ? Math.max(priority, DEFEND_PRIORITY) : priority;
	}

	/**
	 * The realms' guards and archers who put the people first turn on a monster going for someone (the nearest they can
	 * see within {@link #DEFEND_RANGE}) unless they're already on one that is; the {@link #selfFirst} ones only on a monster
	 * eating someone alive.
	 */
	private static void defend(ServerLevel level) {
		java.util.Set<Folk> seen = new java.util.HashSet<>();
		for (net.minecraft.server.level.ServerPlayer player : level.players()) {
			for (Folk f : level.getEntitiesOfClass(Folk.class, player.getBoundingBox().inflate(GUARDS_NEAR),
				f -> f.isAlive() && (f.role() == Folk.GUARD || f.role() == Folk.ARCHER) && f.combatant() && !Downed.isDowned(f) && !Bloodshed.routed(f))) {
				if (!seen.add(f)) {
					continue;
				}
				boolean people = defendsPeople(f);
				LivingEntity had = f.getTarget();
				if (had != null && had.isAlive() && ((people ? atPeople(f, had) : eatingSomeone(f, had)) || had instanceof Mob m && m.getTarget() == f)) {
					// already on a monster at someone, or at them
					continue;
				}
				Mob best = null;
				double bestD = DEFEND_RANGE * DEFEND_RANGE;
				for (Mob m : level.getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(DEFEND_RANGE),
					m -> m.isAlive() && !Downed.isDowned(m) && (people ? atPeople(f, m) : eatingSomeone(f, m)) && !CampBeasts.spares(f, m))) {
					double d = m.distanceToSqr(f);
					if (d < bestD && f.hasLineOfSight(m)) {
						bestD = d;
						best = m;
					}
				}
				if (best != null) {
					f.setTarget(best);
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % KEEP != 0) {
			return;
		}
		ServerLevel overworld = server.overworld();
		long now = overworld.getGameTime();
		SEEN.values().removeIf(s -> now - s.at() > KEEP * 6L || now < s.at());
		for (ServerLevel level : server.getAllLevels()) {
			if (!level.players().isEmpty()) {
				defend(level);
			}
		}
		if (HURRYING.isEmpty()) {
			return;
		}
		// (the sprint itself stops in NpcStamina, which looks at them often)
		HURRYING.values().removeIf(until -> until <= now);
	}
}
