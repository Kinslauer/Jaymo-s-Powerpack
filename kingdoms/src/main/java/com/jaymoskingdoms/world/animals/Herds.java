package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KarmaMarks;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.Temperaments;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Skittish herds (after Better With Mods' improved fleeing). Hurt a herd animal (the {@code jaymoskingdoms:skittish}
 * entity tag: cows, sheep, pigs, goats, horses, llamas, rabbits, chickens) and the others of its kind nearby that see it
 * bolt from the attacker for a few seconds. A player sprinting or breaking blocks near one spooks it too; sneaking never
 * does, and the Stealth pillar's Soft Step perk ({@link Skills}) lets you come closer. A leashed, tamed or named animal
 * doesn't spook (it still panics when hit). Penned animals aren't told apart: a fence holds them anyway.
 * <p>
 * (0.7.560, Andy: "passive animals should run when someone is killed near them") A killing scares every herd animal
 * near enough that sees it (or near enough to hear it, out of sight): someone dying, going down, or a blow landing on
 * the downed. They run from the killer, or from the body if nothing killed it. Only a ridden or tamed animal keeps its
 * head; a leashed one strains at the rope.
 * <p>
 * Known hunters (after Scarify, CC0: mobs fear players as sheep fear wolves; Andy: "Prey could learn to run from a known
 * hunter YES"). A herd animal that sees (or hears, close by) one of its own kind killed by a player or a person
 * ({@link #hunter}) remembers who did it ({@link #KNOWN_HUNTERS}, kept on the animal) and from then on runs from them on
 * sight ({@link #HUNTER_SIGHT}, half as far while they sneak), and its kin run with it. Each killing it sees makes the
 * memory last longer ({@link #MEMORY_TICKS}, at most {@link #MEMORY_MOST}); left alone, it fades. A player who never
 * hunts them is never feared, and a ridden, tamed or leashed animal keeps its head.
 * <p>
 * Spoken to on the hail wheel ({@link AnimalHails}, Andy 2026-12-04: "you can speak to them too"): a soft word
 * ({@link #settle}) stops one running and its kin near with it, and none of them spooks at that player's racket or scent
 * for {@link #SOOTHE_TICKS}; one that knows them for a hunter bolts instead. A shoo ({@link #shoo}) sends one off at a
 * trot for {@link #SHOO_TICKS}.
 */
public final class Herds {
	/** The herd animals. */
	static final TagKey<EntityType<?>> SKITTISH = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("skittish"));
	/** How far a hurt animal's kin panic with it; how close a sprinting or digging player spooks one (blocks). */
	static final double HERD_PANIC_RANGE = 10.0, SPOOK_RANGE = 8.0;
	/** Soft Step: per rank, the spook range shrinks this much; it never shrinks below the minimum. */
	static final double SOFT_STEP_SHRINK = 2.0, SPOOK_MIN = 2.0;
	/** How long they run (ticks); how often a run is re-aimed and sprinters are checked (ticks); how fast and how far they go. */
	static final int FLEE_TICKS = 80, EVERY = 10, RUN = 14, RUN_Y = 5;
	static final double FLEE_SPEED = 1.8;
	/** How far a killing scares herd animals that see it; how close they hear it out of sight (blocks). */
	static final double KILL_SEEN = 16.0, KILL_HEARD = 6.0;

	/** How far a herd animal sees a hunter it knows (blocks; half that while they sneak). */
	static final double HUNTER_SIGHT = 20.0;
	/** How much longer each killing it sees makes its memory of the killer (ticks: three days), and the longest it lasts (ticks: ten days). */
	static final long MEMORY_TICKS = 72000L, MEMORY_MOST = 240000L;

	/** Hunter (UUID) → game time the animal remembers them until. Saved on the animal. */
	static final AttachmentType<Map<String, Long>> KNOWN_HUNTERS = AttachmentRegistry.create(JaymosKingdoms.id("known_hunters"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** How long a soft word keeps an animal from spooking at whoever spoke it (ticks), and how long a shoo sends one off. */
	static final int SOOTHE_TICKS = 20 * 60, SHOO_TICKS = 50;
	/** How fast a shooed animal trots off. */
	static final double SHOO_SPEED = 1.25;

	/** People (not players) some animal fears, until when: looked about for as players are. */
	private static final Map<LivingEntity, Long> PEOPLE_HUNTERS = new WeakHashMap<>();

	/** What it runs from: a creature, or (no creature) a place, where a disaster is coming (Signs). */
	private record Flight(@Nullable Entity from, Vec3 at, long until, double speed) {
		Flight(@Nullable Entity from, Vec3 at, long until) {
			this(from, at, until, FLEE_SPEED);
		}

		Vec3 away() {
			return from != null ? from.position() : at;
		}
	}

	private static final Map<PathfinderMob, Flight> FLIGHTS = new HashMap<>();
	/** An animal spoken softly to → who spoke (UUID) → the game time it stays easy with them until. */
	private static final Map<PathfinderMob, Map<UUID, Long>> SOOTHED = new WeakHashMap<>();

	private Herds() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Herds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FLIGHTS.clear();
			PEOPLE_HUNTERS.clear();
			SOOTHED.clear();
			WARY.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof PathfinderMob hurt && skittish(hurt) && source.getEntity() instanceof LivingEntity attacker
				&& attacker != hurt && hurt.level() instanceof ServerLevel level) {
				panic(level, hurt, attacker);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// (a blow that put someone down, or landed on someone already down)
			if (taken > 0.0F && !skittish(entity) && Downed.isDowned(entity) && entity.level() instanceof ServerLevel level) {
				killing(level, entity, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!skittish(entity) && entity.level() instanceof ServerLevel level) {
				killing(level, entity, source.getEntity());
			}
			if (skittish(entity) && source.getEntity() instanceof LivingEntity killer && hunter(killer) && entity.level() instanceof ServerLevel level) {
				hunted(level, entity, killer);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (player instanceof ServerPlayer sp && !state.canBeReplaced()) {
				spook(sp);
			}
		});
	}

	static boolean skittish(Entity e) {
		return e.getType().builtInRegistryHolder().is(SKITTISH);
	}

	/** It isn't spooked by noise: leashed, someone's (tamed), or named. */
	static boolean calm(PathfinderMob m) {
		return m.isLeashed() || m.hasCustomName() || m instanceof AbstractHorse h && h.isTamed()
			|| m instanceof OwnableEntity o && o.getOwnerReference() != null;
	}

	/** {@code hurt} was hit by {@code attacker}: it and its kind nearby that see it run. */
	private static void panic(ServerLevel level, PathfinderMob hurt, LivingEntity attacker) {
		flee(level, hurt, attacker);
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, hurt.getBoundingBox().inflate(HERD_PANIC_RANGE),
			m -> m != hurt && m.isAlive() && m.getType() == hurt.getType() && !FLIGHTS.containsKey(m))) {
			if (m.distanceToSqr(hurt) <= HERD_PANIC_RANGE * HERD_PANIC_RANGE && m.hasLineOfSight(hurt)) {
				flee(level, m, attacker);
			}
		}
	}

	/** {@code body} was killed or downed by {@code killer} (or by nothing): herd animals near enough run from it. */
	private static void killing(ServerLevel level, LivingEntity body, @Nullable Entity killer) {
		Entity from = killer != null && killer != body && killer.isAlive() ? killer : body;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, body.getBoundingBox().inflate(KILL_SEEN),
			m -> m != body && m.isAlive() && skittish(m) && !FLIGHTS.containsKey(m) && !m.isVehicle() && !owned(m))) {
			double d = m.distanceToSqr(body);
			if (d <= KILL_HEARD * KILL_HEARD || d <= KILL_SEEN * KILL_SEEN && m.hasLineOfSight(body)) {
				flee(level, m, from);
			}
		}
	}

	/** Who a herd learns to fear: a player, or a person (a villager, our folk, an illager). */
	static boolean hunter(Entity e) {
		return e instanceof Player p && !p.isCreative() && !p.isSpectator() || Temperaments.humanoid(e);
	}

	/** {@code body}, a herd animal, was killed by {@code killer}: its kind near enough remember them, and run. */
	private static void hunted(ServerLevel level, LivingEntity body, LivingEntity killer) {
		long now = level.getGameTime();
		String who = killer.getUUID().toString();
		boolean any = false;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, body.getBoundingBox().inflate(KILL_SEEN),
			m -> m != body && m.isAlive() && m.getType() == body.getType() && !owned(m))) {
			double d = m.distanceToSqr(body);
			if (d <= KILL_HEARD * KILL_HEARD || d <= KILL_SEEN * KILL_SEEN && m.hasLineOfSight(body)) {
				Map<String, Long> known = new HashMap<>(m.getAttachedOrElse(KNOWN_HUNTERS, Map.of()));
				known.values().removeIf(until -> until <= now);
				known.merge(who, now + MEMORY_TICKS, (was, fresh) -> Math.min(now + MEMORY_MOST, was + MEMORY_TICKS));
				m.setAttached(KNOWN_HUNTERS, known);
				any = true;
				if (!FLIGHTS.containsKey(m) && !m.isVehicle()) {
					flee(level, m, killer);
				}
			}
		}
		if (any && !(killer instanceof Player)) {
			PEOPLE_HUNTERS.merge(killer, now + MEMORY_MOST, Math::max);
		}
	}

	/** Whether {@code m} remembers {@code hunter} as one who kills its kind. */
	static boolean knows(PathfinderMob m, Entity hunter) {
		Map<String, Long> known = m.getAttached(KNOWN_HUNTERS);
		if (known == null) {
			return false;
		}
		Long until = known.get(hunter.getUUID().toString());
		return until != null && until > m.level().getGameTime();
	}

	/** Herd animals that know {@code hunter} and see it run from it, and their kin with them. */
	private static void watchFor(ServerLevel level, LivingEntity hunter) {
		double r = hunter.isShiftKeyDown() ? HUNTER_SIGHT / 2.0 : HUNTER_SIGHT;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, hunter.getBoundingBox().inflate(r),
			m -> m.isAlive() && skittish(m) && m.hasAttached(KNOWN_HUNTERS) && !FLIGHTS.containsKey(m) && !m.isVehicle() && !m.isLeashed() && !owned(m))) {
			if (m.distanceToSqr(hunter) <= r * r && knows(m, hunter) && m.hasLineOfSight(hunter)) {
				panic(level, m, hunter);
			}
		}
	}

	/** Someone's animal (tamed), which trusts its keeper more than its fear. */
	private static boolean owned(PathfinderMob m) {
		return m instanceof AbstractHorse h && h.isTamed() || m instanceof OwnableEntity o && o.getOwnerReference() != null;
	}

	/** How close {@code player} may come before a herd animal spooks (Soft Step shrinks it). */
	static double spookRange(ServerPlayer player) {
		return Math.max(SPOOK_MIN, SPOOK_RANGE - SOFT_STEP_SHRINK * Skills.rank(player, Skills.Perk.SOFT_STEP));
	}

	/** {@code player} made a racket: herd animals near enough that see them run. Sneaking never spooks. */
	private static void spook(ServerPlayer player) {
		// (Andy's pick A1: light calms the beasts, from its first stage)
		if (player.isShiftKeyDown() || player.isSpectator() || KarmaMarks.calms(player, 1) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		double r = spookRange(player);
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(r),
			m -> m.isAlive() && skittish(m) && !FLIGHTS.containsKey(m) && !calm(m) && !soothed(m, player))) {
			if (m.distanceToSqr(player) <= r * r && m.hasLineOfSight(player)) {
				flee(level, m, player);
			}
		}
	}

	private static void flee(ServerLevel level, PathfinderMob m, Entity from) {
		FLIGHTS.put(m, new Flight(from, from.position(), level.getGameTime() + FLEE_TICKS));
		run(m, from.position(), FLEE_SPEED);
	}

	/**
	 * (Medieval picks, nd-signs) Animals know first: every herd animal within {@code range} of {@code near} runs from
	 * {@code from} (where a disaster is coming) for {@code ticks}. Only a ridden or tamed animal keeps its head.
	 */
	public static void dread(ServerLevel level, Vec3 near, Vec3 from, double range, int ticks) {
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new net.minecraft.world.phys.AABB(near, near).inflate(range),
			m -> m.isAlive() && skittish(m) && !FLIGHTS.containsKey(m) && !m.isVehicle() && !owned(m))) {
			FLIGHTS.put(m, new Flight(null, from, level.getGameTime() + ticks));
			run(m, from, FLEE_SPEED);
		}
	}

	// ---- scent on the wind (Hoarfrost picks, sc_prey) ------------------------------------------------------------

	/**
	 * Small game and loose livestock that smell a player on the wind ({@code jaymoskingdoms:scent_prey}: the skittish herd
	 * animals, and squirrels, ducks, boar, marmots and mice where those mods are in). Grazing herds and deer have their own
	 * lookouts ({@code HerdWays}, {@link ShyDeer}).
	 */
	static final TagKey<EntityType<?>> SCENT_PREY = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("scent_prey"));
	/** Blocks an animal smells a walking player from in still air (times sneaking, rain and wounds, and the wind), and the most it ever looks. */
	static final double SCENT_RANGE = 16.0, SCENT_FAR = 40.0;
	/** A known hunter's scent carries this many times as far. */
	static final double SCENT_KNOWN = 1.6;
	/** Animals at home, near a settlement's seat (blocks) or in lamplight (block light), are used to people's smell. */
	static final double SCENT_SETTLED = 64.0;
	static final int SCENT_LIT = 6;
	/** A first whiff makes an animal lift its head and look upwind; still smelled this many ticks on, it bolts. */
	static final long WARY_TICKS = 40, WARY_KEEP = 200;
	private static final Map<PathfinderMob, Long> WARY = new WeakHashMap<>();

	static boolean scentPrey(Entity e) {
		return e.getType().builtInRegistryHolder().is(SCENT_PREY);
	}

	/** Animals downwind of {@code player} that catch their scent look up, then run. */
	private static void smell(ServerLevel level, ServerPlayer player) {
		if (KarmaMarks.calms(player, 1)) {
			// (Andy's pick A1: light calms the beasts; one that knows a hunter still runs from what it saw, Herds' killing)
			return;
		}
		double base = SCENT_RANGE * com.jaymoskingdoms.wild.WolfStalkers.shares(level, player);
		long now = level.getGameTime();
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(SCENT_FAR),
			m -> m.isAlive() && scentPrey(m) && !FLIGHTS.containsKey(m) && !calm(m) && !m.isVehicle() && !m.isPassenger() && !soothed(m, player))) {
			boolean known = knows(m, player);
			double reach = base * com.jaymoskingdoms.wild.WolfStalkers.windShare(level, player.position(), m.position()) * (known ? SCENT_KNOWN : 1.0);
			reach = Math.min(reach, SCENT_FAR);
			if (m.distanceToSqr(player) > reach * reach || !known && home(level, m)) {
				continue;
			}
			Long since = WARY.get(m);
			if (since == null || now - since > WARY_KEEP) {
				WARY.put(m, now);
				// it lifts its head into the wind, toward where the smell comes from
				m.getNavigation().stop();
				m.getLookControl().setLookAt(player.getX(), player.getEyeY(), player.getZ(), 30.0F, 30.0F);
			} else if (now - since >= WARY_TICKS) {
				WARY.remove(m);
				flee(level, m, player);
			}
		}
	}

	/** {@code m} lives among people: near a settlement's seat, or in lamplight. */
	static boolean home(ServerLevel level, PathfinderMob m) {
		BlockPos pos = m.blockPosition();
		return level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos) >= SCENT_LIT
			|| level.dimension() == net.minecraft.world.level.Level.OVERWORLD && Factions.near(level.getServer(), pos, SCENT_SETTLED) != null;
	}

	private static void tick(MinecraftServer server) {
		long ticks = server.getTickCount();
		if (ticks % EVERY == 0) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (!Loaded.under(p)) {
					continue;
				}
				if (p.isSprinting()) {
					spook(p);
				}
				if (!p.isSpectator() && !p.isCreative() && p.level() instanceof ServerLevel level) {
					watchFor(level, p);
					smell(level, p);
				}
			}
			PEOPLE_HUNTERS.entrySet().removeIf(e -> !e.getKey().isAlive() || e.getValue() <= e.getKey().level().getGameTime());
			PEOPLE_HUNTERS.keySet().forEach(h -> {
				if (h.level() instanceof ServerLevel level) {
					watchFor(level, h);
				}
			});
		}
		Iterator<Map.Entry<PathfinderMob, Flight>> it = FLIGHTS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<PathfinderMob, Flight> e = it.next();
			PathfinderMob m = e.getKey();
			if (!m.isAlive() || m.isRemoved() || m.level().getGameTime() > e.getValue().until()) {
				it.remove();
			} else if (ticks % EVERY == 0 || m.getNavigation().isDone()) {
				run(m, e.getValue().away(), e.getValue().speed());
			}
		}
	}

	/** It heads for a spot away from {@code from}: through its brain if it has one that walks, else its navigation. */
	private static void run(PathfinderMob m, Vec3 from, double speed) {
		Vec3 to = DefaultRandomPos.getPosAway(m, RUN, RUN_Y, from);
		if (to == null) {
			return;
		}
		if (m.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			BehaviorUtils.setWalkAndLookTargetMemories(m, BlockPos.containing(to), (float)speed, 0);
		} else {
			m.getNavigation().moveTo(to.x, to.y, to.z, speed);
		}
	}

	// ---- spoken to on the hail wheel (AnimalHails) ---------------------------------------------------------------

	/** {@code m} was spoken softly to by {@code by} lately, and won't spook at their racket or scent. */
	static boolean soothed(PathfinderMob m, Entity by) {
		Map<UUID, Long> who = SOOTHED.get(m);
		Long until = who == null ? null : who.get(by.getUUID());
		return until != null && until > m.level().getGameTime();
	}

	/**
	 * {@code player} spoke softly to {@code m}: it stops running, and (with {@code herd}) so do its kind within
	 * {@link #HERD_PANIC_RANGE}; none of them spooks at {@code player} for {@link #SOOTHE_TICKS}. One that knows them for a
	 * hunter (unless {@code trusting}: their own pet) bolts instead, and this is false.
	 */
	static boolean settle(ServerLevel level, PathfinderMob m, Player player, boolean herd, boolean trusting) {
		if (!trusting && knows(m, player)) {
			panic(level, m, player);
			return false;
		}
		long until = level.getGameTime() + SOOTHE_TICKS;
		calmFrom(m, player, until);
		if (herd) {
			for (PathfinderMob kin : level.getEntitiesOfClass(PathfinderMob.class, m.getBoundingBox().inflate(HERD_PANIC_RANGE),
				k -> k != m && k.isAlive() && k.getType() == m.getType() && !knows(k, player))) {
				if (kin.distanceToSqr(m) <= HERD_PANIC_RANGE * HERD_PANIC_RANGE) {
					calmFrom(kin, player, until);
				}
			}
		}
		return true;
	}

	private static void calmFrom(PathfinderMob m, Player player, long until) {
		if (FLIGHTS.remove(m) != null) {
			m.getNavigation().stop();
			if (m.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
				m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		}
		WARY.remove(m);
		SOOTHED.computeIfAbsent(m, k -> new HashMap<>()).put(player.getUUID(), until);
	}

	/** {@code m} wouldn't stand for {@code player}'s hand on it (AnimalHails' petting): it bolts. */
	static void bolt(ServerLevel level, PathfinderMob m, Player player) {
		Map<UUID, Long> who = SOOTHED.get(m);
		if (who != null) {
			who.remove(player.getUUID());
		}
		flee(level, m, player);
	}

	/** {@code player} shooed {@code m}: it trots off from them a while. */
	static void shoo(ServerLevel level, PathfinderMob m, Player player) {
		Map<UUID, Long> who = SOOTHED.get(m);
		if (who != null) {
			who.remove(player.getUUID());
		}
		FLIGHTS.put(m, new Flight(player, player.position(), level.getGameTime() + SHOO_TICKS, SHOO_SPEED));
		run(m, player.position(), SHOO_SPEED);
	}

	/**
	 * How {@code m} feels about {@code player} just now, for the hail wheel's middle: 2 running (from anyone), 1 wary of
	 * them (it caught their scent, or knows them for a hunter), 0 calm.
	 */
	static int feeling(PathfinderMob m, Player player) {
		if (FLIGHTS.containsKey(m)) {
			return 2;
		}
		Long since = WARY.get(m);
		return since != null && m.level().getGameTime() - since <= WARY_KEEP || knows(m, player) ? 1 : 0;
	}
}
