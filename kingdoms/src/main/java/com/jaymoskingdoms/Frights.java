package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.fight.pathing.WalkSearches;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.faith.PatronChampion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.12) Villagers (MCA's too) are afraid of monsters, as they are of fire ({@link Firefighting}): one that sees an
 * enderman, a zombie, a skeleton, a creeper, a spider or any other monster nearby runs, home to its bed if that's
 * near and away from the monster, else simply away; some grown ones fetch the nearest child first and take it along.
 * They stay hidden a while after the monster's gone. A raider or a barbarian counts as a monster too.
 * <p>Andy (2026-11-14), at a barbarian camp at night: "barbarians were running screaming from mobs? i can understand
 * someone timid but they were all doing it". Not everyone runs ({@link #standsFirm}): whoever keeps a post or is already
 * in a fight ({@link BlastFright#standsGround}), and the people of a camp (barbarians, orcs, goblins, pirates), who
 * aren't village folk, unless they're timid. Nor does anyone take fright at their own side's people.
 * <p>Andy (2026-12-01), a village burning with skeletons in it and nobody hurrying: "these NPCS need to act primarily out
 * of self preservation, or their family if they have one". The frightened sprint ({@link Emergencies#hurry}); fright
 * spreads, so whoever sees a neighbour within {@link #SPREAD} run from something runs from it too (once removed: word
 * heard second-hand isn't passed on again); and a parent with their own child near goes for that child first, always,
 * before running ({@link #ownChild}).
 * <p>Andy (2026-12-04), a village almost massacred by its risen dead at night: "seemingly they didnt know they were
 * being attacked? the last one was burying a body despite the whole village being attacked". <b>The cry</b>
 * ({@link #cry}): a person struck or killed by a monster in a settlement (the victim, or whoever saw it) cries out, and
 * the word is passed on from person to person as a fire's is ({@link FireAlarm}): everyone within {@link #SHOUT} hears
 * it, a sleeper wakes, and a moment later cries it on. The settlement's bell rings (its sound only) and its guards are
 * called ({@link AlarmBells#alarm}). Who has the word: a guard turns on the monster nearest it, the brave go to where
 * it was cried ({@link TakeCover} has them go at a monster they see), and everyone else goes home and stays in while
 * the monsters are about ({@link #shelter}), a parent taking their child. Once no monster has been near where it
 * started for {@link #CALM_TICKS}, someone says it's over. Chores (burying the dead, carrying them) are put down by
 * anyone with a fight or a monster on their hands ({@link #threatened}).
 */
public final class Frights {
	/** How often villagers look about them (ticks); how close a monster frightens them; how close to a seat they're watched. */
	static final int EVERY = 10;
	static final double FRIGHT = 16.0, WATCHED = 96.0;
	/** How near a neighbour running scared must be (and in sight) for the fright to pass on; how near one's own child must be to go for it. */
	static final double SPREAD = 10.0, OWN_CHILD = 24.0;
	/** How far they run; how near home must be to run there; how long they keep hiding (ticks). */
	static final int RUN = 14, HOME_NEAR = 40;
	static final long HIDE_TICKS = 200L;
	/** The share of grown villagers who take a child along, and their pace; the pace of one only going in out of the night. */
	static final float TAKE_CHILD = 0.35F, SPEED = 0.85F, WALK = 0.5F;

	/**
	 * Where it runs, with which child, until when, and at what pace. {@code cover}: it's only going in out of the rain or
	 * the night ({@link #cover}), not frightened: Jade says it's going home or sheltering, and a monster that turns up
	 * frightens it at once. {@code from}: what it's running from (null if nowhere in particular), and {@code heard}: it only
	 * caught the fright from a neighbour, so doesn't pass it on.
	 */
	private record Fright(BlockPos to, @Nullable UUID child, long until, boolean cover, float speed, @Nullable Vec3 from, boolean heard) {
		Fright(BlockPos to, @Nullable UUID child, long until) {
			this(to, child, until, false, SPEED, null, false);
		}

		Fright(BlockPos to, @Nullable UUID child, long until, Vec3 from) {
			this(to, child, until, false, SPEED, from, false);
		}
	}

	private static final Map<UUID, Fright> FRIGHTS = new HashMap<>();
	/** Even a brave worker who stands their ground puts work aside until the fight goes quiet. */
	private static final Map<UUID, Long> FIGHT_UNTIL = new HashMap<>();

	// ---- getting nowhere ----
	/**
	 * Andy (2026-12-04), the Queen of Caelmarch against a tree in a forest: "she is running in place from nothing". The spot she
	 * was sent to ({@link #away}) was one she couldn't reach, and the run was asked for again every {@link #EVERY} ticks, so
	 * {@link Unstick} giving the walk up never stuck. Now one running for cover who has moved less than {@link #HEADWAY}
	 * blocks across in {@link #STALL_LOOKS} looks is sent somewhere it can reach, away from what it's running from (at most
	 * {@link #REPICKS} times); with nowhere to go it stays put and hides where it is ({@link #CORNERED_TICKS}) instead of
	 * running on the spot.
	 */
	static final double HEADWAY = 0.6, ARRIVED = 1.5;
	/**
	 * Still hiding with the monster in sight, a frightened one is looked at again every so often ({@link #tick}), and at
	 * once, every look, if it's at its spot and the monster is a danger to it there: coming nearer since the last look (by
	 * more than {@link #CLOSING}), after it ({@code Mob#getTarget}), or within {@link #SAFE_FROM} of it. If the spot is at
	 * least {@link #SAFE_FROM} from the monster, and it's within {@link #NEAR_SPOT} of the spot with the monster no danger
	 * there, or still running there and the spot is farther from the monster than it is, it stays (or keeps running) there
	 * without its way being looked for again (the Deck at night: every frightened villager in sight of the risen dead had up
	 * to six ways looked for every five seconds). Otherwise it takes fright again as ever ({@link #frighten}). A monster is
	 * only seen within {@link #FRIGHT}, so {@link #SAFE_FROM} is three quarters of that: at the very edge of sight, still,
	 * and not after it, a monster is left to stand.
	 */
	static final double NEAR_SPOT = 3.0, SAFE_FROM = FRIGHT * 0.75, CLOSING = 0.5;
	/**
	 * {@link #TURNED_AWAY}: one whose look for somewhere else to run was put off this many looks in a row, the town's ways
	 * for the tick being spent ({@link TakeCover#spendPath}), hides where it is ({@link #CORNERED_TICKS}) rather than run on
	 * the spot waiting its turn.
	 */
	static final int STALL_LOOKS = 4, REPICKS = 2, CORNERED_TICKS = 200, AWAY_TRIES = 4, TURNED_AWAY = 3;

	/**
	 * Where a frightened one (or one going in) was when it last made headway, how many looks since, how often it was sent
	 * elsewhere, how many looks in a row its look for somewhere else was put off ({@link #TURNED_AWAY}), until when it hides
	 * where it is, and what it was last sent to ({@link #walk}: a spot, or the child it went for), so a walk the game gave up
	 * on isn't asked for again ({@link #walkFailed}); {@code child}, the same for the child it takes along (that child,
	 * {@code childId}: another child starts afresh), where that child was last sent. {@code monster} and {@code monsterFrom}:
	 * the monster it last saw and how far off across it was then ({@link #CLOSING}).
	 */
	private static final class Stall {
		@Nullable Vec3 at;
		int still, repicks, turnedAway;
		long cornered = Long.MIN_VALUE;
		@Nullable Object sent;
		@Nullable Stall child;
		@Nullable UUID childId, monster;
		double monsterFrom;

		Stall child(UUID id) {
			if (child == null || !id.equals(childId)) {
				child = new Stall();
				childId = id;
			}
			return child;
		}
	}

	private static final Map<UUID, Stall> STALLS = new HashMap<>();

	// ---- the cry ----
	/** How far a cry is heard; how far round where it started its monsters are looked for; how far the rung bell is heard (blocks). */
	static final double SHOUT = 20.0, GATHER = 48.0, BELL_HEARD = 40.0;
	/** A chore is put down with a monster this near, in sight (blocks); the brave go to within this of where it was cried. */
	static final double THREAT = 12.0, BRAVE_NEAR = 6.0;
	/** How long before one who heard it cries it on (ticks, at least and at most); how long the word holds unless renewed. */
	static final int PASS_MIN = 15, PASS_MAX = 40;
	static final long WORD_TICKS = 20L * 60;
	/** The bell rings this often while it stands; it stands down after this long with no monster near (ticks). */
	static final long BELL_EVERY = 50L, CALM_TICKS = 20L * 10;
	/** The most given the word each round (a town turning out doesn't all happen in one tick); civilians run home if it's this near. */
	static final int MOST_RAISED = 64, SHELTER_HOME = 64;
	/** Lines each (lang {@code talk.jaymoskingdoms.attack_alarm.<key>.<n>}). */
	static final int CRY_LINES = 6, PASS_LINES = 8, OVER_LINES = 5;

	/** Where a cry started, its settlement, its bell, and when a monster was last seen near it. */
	private static final class Attack {
		final BlockPos at;
		final int faction;
		final @Nullable BlockPos bell;
		long rang = Long.MIN_VALUE, seen;

		Attack(BlockPos at, int faction, @Nullable BlockPos bell, long now) {
			this.at = at;
			this.faction = faction;
			this.bell = bell;
			this.seen = now;
		}
	}

	/** Who has the word: of which cry, when they cry it on (Long.MAX_VALUE once they have), and till when it holds. */
	private static final class Word {
		final Attack attack;
		long passAt, until;

		Word(Attack attack, long passAt, long until) {
			this.attack = attack;
			this.passAt = passAt;
			this.until = until;
		}
	}

	private static final List<Attack> ATTACKS = new ArrayList<>();
	private static final Map<UUID, Word> WORD = new HashMap<>();

	private Frights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Frights::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FRIGHTS.clear();
			FIGHT_UNTIL.clear();
			STALLS.clear();
			ATTACKS.clear();
			WORD.clear();
		});
	}

	/** (0.5.21) It's running from a monster, or hiding from one (or going in out of the rain or the night: {@link #cover}). */
	public static boolean afraid(UUID villager) {
		return FRIGHTS.containsKey(villager);
	}

	/** It's frightened: running from a monster, a blast, a twister or a war party, not only going in out of the weather. */
	public static boolean scared(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && !f.cover();
	}

	/** It's let go of whatever it was running from or hiding from: the danger's past ({@link StormCellars}, coming up after a tornado). */
	static void calm(UUID villager) {
		FRIGHTS.remove(villager);
	}

	/**
	 * (Andy's picks c3 and c4, 2026-12-19) It panics at the bloodshed at {@code from} ({@link Panics}) and runs to hide at
	 * {@code to} until {@code until}: its own child near it goes along, always. A fright it's in already keeps its spot.
	 */
	static void panic(ServerLevel level, Villager v, BlockPos to, Vec3 from, long until) {
		if (GuildHorn.steadied(v)) {
			return;
		}
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && !had.cover()) {
			if (had.until() < until) {
				FRIGHTS.put(v.getUUID(), new Fright(had.to(), had.child(), until, false, had.speed(), had.from() != null ? had.from() : from, had.heard()));
			}
			return;
		}
		UUID child = had != null ? had.child() : null;
		if (child == null) {
			Villager own = ownChild(level, v);
			child = own == null ? null : own.getUUID();
		}
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.7F, 1.3F);
		Fright fright = new Fright(to, child, until, false, SPEED, from, false);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/** It keeps hiding (or running) where it is till {@code until}, if it's frightened: its spot isn't changed. */
	static void hold(UUID villager, long until) {
		Fright had = FRIGHTS.get(villager);
		if (had != null && !had.cover() && had.until() < until) {
			FRIGHTS.put(villager, new Fright(had.to(), had.child(), until, false, had.speed(), had.from(), had.heard()));
		}
	}

	/** Where it's running to or hiding at, frightened; null if it isn't. */
	public static @Nullable BlockPos runningTo(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && !f.cover() ? f.to() : null;
	}

	/** The child it's taking along, if it's frightened and has one. */
	static @Nullable UUID taking(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && !f.cover() ? f.child() : null;
	}

	/** Where it's going in out of the rain or the night ({@link #cover}); null if it isn't, or is frightened instead. */
	public static @Nullable BlockPos covering(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && f.cover() ? f.to() : null;
	}

	/** Every spot someone is running to or going in to just now (so two aren't sent to the same one: {@link TakeCover}, {@link Elbowroom}). */
	public static java.util.Set<BlockPos> headedTo() {
		java.util.Set<BlockPos> to = new java.util.HashSet<>();
		for (Fright f : FRIGHTS.values()) {
			to.add(f.to());
		}
		return to;
	}

	/**
	 * {@code villager}, running or going in to a spot it shares with others, is given its own spot {@code to} instead
	 * ({@link Elbowroom}): the same fright or cover, held as long, only somewhere else. Nothing if it has none.
	 */
	public static void redirect(UUID villager, BlockPos to) {
		Fright f = FRIGHTS.get(villager);
		if (f == null) {
			return;
		}
		FRIGHTS.put(villager, new Fright(to.immutable(), f.child(), f.until(), f.cover(), f.speed(), f.from(), f.heard()));
		STALLS.remove(villager);
	}

	/**
	 * Once a look of {@link Panics}: {@code v}, hiding from bloodshed, keeps making for its spot. In a town {@link #tick} sees to
	 * that; anywhere else (a lone house, an inn on the road) nobody would set its walk again, nor find it another spot once stuck.
	 */
	static void keepOn(ServerLevel level, Villager v, long now) {
		Fright fright = FRIGHTS.get(v.getUUID());
		if (fright != null && !watched(level, v)) {
			fright = headway(level, v, fright, now);
		}
		if (fright != null) {
			flee(level, v, fright);
		}
	}

	/** {@code v} is in reach of a town's looks ({@link #tick}). */
	private static boolean watched(ServerLevel level, Villager v) {
		if (level != Factions.level(level.getServer())) {
			return false;
		}
		for (Faction f : Factions.all(level.getServer())) {
			if (!f.fallen() && new AABB(f.seat()).inflate(WATCHED).intersects(v.getBoundingBox()) && level.isPositionEntityTicking(f.seat())) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		FIGHT_UNTIL.values().removeIf(until -> until <= now);
		FRIGHTS.values().removeIf(f -> f.until() < now);
		STALLS.keySet().retainAll(FRIGHTS.keySet());
		if (!ATTACKS.isEmpty() || !WORD.isEmpty()) {
			word(level, now);
		}
		// (from a different town and person each look: the ways that may be looked for each tick go round, not to the same few)
		long round = now / EVERY;
		for (Faction f : TakeCover.rotated(Factions.all(server), round)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Villager v : TakeCover.rotated(level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED),
				v -> v.isAlive() && !Vampires.exposed(v)), round)) {
				if (standsFirm(server, v)) {
					FRIGHTS.remove(v.getUUID());
					continue;
				}
				calmIfHarmless(v);
				LivingEntity monster = monster(level, v, f);
				Fright fright = FRIGHTS.get(v.getUUID());
				if (monster != null) {
					if (fright == null || fright.cover()) {
						// (0.6.11) a symbiote, a shade, an alien: they cry out what it is
						Oddities.cry(level, v, monster, f);
					}
					if (Bloodshed.attacker(monster) && !WORD.containsKey(v.getUUID())) {
						// one that has just hurt someone, in the town: the cry goes up
						cry(level, v, monster);
					}
					// (one only going in out of the night takes fright at once, and runs from it, not on to where it was going)
					// (one going home on the word of an attack runs from a monster it meets on the way)
					// (one hiding at its spot with the monster coming on, after it, or near is looked at again at once)
					boolean danger = fright != null && danger(v, monster);
					if (fright == null || fright.cover() || fright.heard() || fright.until() - now < HIDE_TICKS / 2
						|| fright.from() == null && WORD.containsKey(v.getUUID()) || danger && atSpot(v, fright)) {
						if (stillSafe(v, fright, monster.position(), danger)) {
							// (hiding, or running, somewhere still well away from it: it keeps at that, no way looked for)
							fright = new Fright(fright.to(), fright.child(), Math.max(fright.until(), now + Temperaments.hideTicks(v, HIDE_TICKS)),
								false, fright.speed(), monster.position(), false);
							FRIGHTS.put(v.getUUID(), fright);
						} else {
							fright = frighten(level, v, monster.position(), now, false);
						}
					}
				} else if (fright == null || fright.cover()) {
					// a neighbour running from something: run from it too; a guard standing aside, from the fight it stays out of
					Vec3 from = caught(level, v);
					if (from == null) {
						from = Emergencies.standingAside(v);
					}
					if (from != null) {
						fright = frighten(level, v, from, now, true);
					}
				}
				if (fright != null) {
					fright = headway(level, v, fright, now);
					if (fright != null) {
						flee(level, v, fright);
					}
				}
			}
		}
	}

	/**
	 * {@code v}, already running from a monster it saw (not word, not only going in), has a spot still well away from the
	 * monster now at {@code monster} ({@link #SAFE_FROM}): it's at or near it ({@link #NEAR_SPOT}) and the monster is no
	 * {@code danger} to it there ({@link #danger}), or it's running there and the spot is farther from the monster than it is.
	 */
	private static boolean stillSafe(Villager v, @Nullable Fright fright, Vec3 monster, boolean danger) {
		if (fright == null || fright.cover() || fright.heard() || fright.from() == null) {
			return false;
		}
		Vec3 spot = Vec3.atBottomCenterOf(fright.to());
		double spotFrom = across(spot, monster);
		if (spotFrom < SAFE_FROM) {
			return false;
		}
		return atSpot(v, fright) ? !danger : spotFrom > across(v.position(), monster);
	}

	/** {@code v} is at or near its spot ({@link #NEAR_SPOT}), hiding there rather than running to it. */
	private static boolean atSpot(Villager v, Fright fright) {
		return across(v.position(), Vec3.atBottomCenterOf(fright.to())) <= NEAR_SPOT;
	}

	/**
	 * {@code monster}, in {@code v}'s sight, is a danger to it where it is: it's after {@code v}, within {@link #SAFE_FROM}, or
	 * nearer than at the last look by more than {@link #CLOSING} (the same monster). Notes how far off it is for the next look.
	 */
	private static boolean danger(Villager v, LivingEntity monster) {
		Stall s = STALLS.computeIfAbsent(v.getUUID(), k -> new Stall());
		double from = across(v.position(), monster.position());
		boolean closing = monster.getUUID().equals(s.monster) && from < s.monsterFrom - CLOSING;
		s.monster = monster.getUUID();
		s.monsterFrom = from;
		return closing || from < SAFE_FROM || monster instanceof Mob m && m.getTarget() == v;
	}

	/**
	 * Once a look: {@code v}, running to {@code fright}'s spot, has it got anywhere? Stuck ({@link #STALL_LOOKS} looks with no
	 * {@link #HEADWAY}), or its walk there given up by the game as out of reach ({@link #walkFailed}), it's sent to a spot it
	 * can reach away from what it's running from; with none (or after {@link #REPICKS}), it hides where it stands. The fright
	 * itself holds (no idle talk) either way.
	 * <p>
	 * One only going in out of the night or the rain ({@link #cover}) that is stuck the same way is in already if there's a
	 * roof over it, and stays where it is; else the spot is given up ({@link TakeCover#gaveUp}) and it looks for another way
	 * in a little later. Asked for again every look, a walk to a spot it couldn't reach was searched for again every second
	 * or two all night (the Deck, a big town at night with its risen dead walking: 35 to 44 of 90 samples of the server thread
	 * were these searches). Returns null if it let go of the spot.
	 * <p>
	 * There already ({@link #arrived}), or carried, asleep, downed or bound, it isn't failing, whatever the game noted: a
	 * spot whose own block isn't one it can stand on leaves the game's note that it can't be reached set even once it
	 * walked up to it.
	 */
	private static @Nullable Fright headway(ServerLevel level, Villager v, Fright fright, long now) {
		UUID id = v.getUUID();
		Vec3 here = v.position();
		Stall s = STALLS.computeIfAbsent(id, k -> new Stall());
		if (arrived(v, fright.to()) || v.isPassenger() || v.isSleeping() || Downed.isDowned(v) || Captives.bound(v)) {
			s.at = null;
			s.still = 0;
			if (arrived(v, fright.to())) {
				// (got there: a walk set there again later, if it strays, is a new one, not the one the game gave up on)
				s.sent = null;
			}
			return fright;
		}
		boolean failed = walkFailed(v, s, fright.to());
		if (!failed) {
			if (s.at == null || across(here, s.at) > HEADWAY) {
				s.at = here;
				s.still = 0;
				s.turnedAway = 0;
				return fright;
			}
			if (++s.still < STALL_LOOKS) {
				return fright;
			}
		}
		if (!fright.cover() && fright.from() != null && s.repicks < REPICKS && !TakeCover.pathsLeft(now, false)
			&& ++s.turnedAway < TURNED_AWAY) {
			// (enough ways looked for this tick, across the town: it looks for somewhere else next look; put off
			// TURNED_AWAY looks running, it hides where it is: below)
			return fright;
		}
		s.still = 0;
		if (fright.cover()) {
			if (!level.canSeeSky(v.blockPosition().above())) {
				// under a roof already, if not quite where it was going: it stays where it is
				Fright in = new Fright(v.blockPosition(), fright.child(), fright.until(), true, fright.speed(), null, false);
				FRIGHTS.put(id, in);
				return in;
			}
			FRIGHTS.remove(id);
			STALLS.remove(id);
			stopWalkTo(v, fright.to());
			TakeCover.gaveUp(id, fright.to(), now);
			return null;
		}
		BlockPos to = null;
		if (fright.from() != null && s.repicks < REPICKS && s.turnedAway < TURNED_AWAY) {
			s.repicks++;
			to = outOfDen(level, v, now);
			if (to == null) {
				to = reachableAway(v, fright.from(), now);
			}
			if (to == null && !TakeCover.pathsLeft(now, false) && ++s.turnedAway < TURNED_AWAY) {
				// (cut short by the town's searches this tick, not found wanting: again next look)
				s.repicks--;
				s.still = STALL_LOOKS;
				return fright;
			}
			if (to != null) {
				s.turnedAway = 0;
			}
		}
		if (to == null) {
			// nowhere it can get to (or put off too often): it hides where it is a while, rather than run on the spot
			corner(s, now);
			to = v.blockPosition();
		}
		Fright moved = new Fright(to, null, fright.until(), fright.cover(), fright.speed(), fright.from(), fright.heard());
		FRIGHTS.put(id, moved);
		return moved;
	}

	/** It found nowhere to run ({@code s}, its stall): it hides where it is for {@link #CORNERED_TICKS}, no more looks for elsewhere. */
	private static void corner(Stall s, long now) {
		s.repicks = REPICKS;
		s.turnedAway = 0;
		s.cornered = now + CORNERED_TICKS;
	}

	/** {@code v} found nowhere to run lately ({@link #headway}): it stays where it is. */
	private static boolean cornered(Villager v, long now) {
		Stall s = STALLS.get(v.getUUID());
		return s != null && now < s.cornered;
	}

	/**
	 * {@code v}, frightened somewhere it couldn't run from by itself and just put out of it ({@link Underworld}: a den, its
	 * shaft or its fight pit), runs on from where it now stands: to a spot it can reach away from what it was running from,
	 * else it hides where it is. Its stalls are forgotten, so it isn't taken for cornered up there.
	 */
	static void outOf(ServerLevel level, Villager v) {
		STALLS.remove(v.getUUID());
		Fright f = FRIGHTS.get(v.getUUID());
		if (f == null || f.cover()) {
			return;
		}
		BlockPos to = f.from() == null ? null : reachableAway(v, f.from(), level.getGameTime());
		Fright moved = new Fright(to != null ? to : v.blockPosition(), null, f.until(), false, f.speed(), f.from(), f.heard());
		FRIGHTS.put(v.getUUID(), moved);
		flee(level, v, moved);
	}

	/**
	 * MCA's villagers panic (the game's panic: arms up, running) while whoever hurt them is within six blocks. One lying
	 * downed or tied up is no danger to anyone, so it's forgotten and they calm down, instead of panicking on the spot
	 * beside a body.
	 */
	private static void calmIfHarmless(Villager v) {
		Optional<LivingEntity> hurter = v.getBrain().getMemoryInternal(MemoryModuleType.HURT_BY_ENTITY);
		if (hurter != null && hurter.isPresent() && (Downed.isDowned(hurter.get()) || Captives.bound(hurter.get()))) {
			v.getBrain().eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
		}
	}

	/**
	 * A spot {@code v} can walk to, about {@link #RUN} blocks off and away from {@code from}; null if it finds none, or the
	 * ways that may be looked for this tick ran out first ({@link TakeCover#spendPath}).
	 */
	private static @Nullable BlockPos reachableAway(Villager v, Vec3 from, long now) {
		for (int i = 0; i < AWAY_TRIES; i++) {
			Vec3 p = LandRandomPos.getPosAway(v, RUN, 7, from);
			if (p == null) {
				continue;
			}
			BlockPos at = BlockPos.containing(p);
			if (DenWays.near(at)) {
				// (never onto a den's way in: a crowd there gives it away)
				continue;
			}
			if (reaches(v, at, now) == Boolean.TRUE) {
				return at;
			}
		}
		return null;
	}

	/** Down in a speakeasy ({@link Underworld#wayOut}): the spot up beside its hatch, if {@code v} has a path there; else null. */
	private static @Nullable BlockPos outOfDen(ServerLevel level, Villager v, long now) {
		if (Underworld.hand(v) != null) {
			// (the den's own stay down and hide behind the bar: Underworld's keepHome)
			return null;
		}
		BlockPos out = Underworld.wayOut(level, v.position());
		return out != null && reaches(v, out, now) == Boolean.TRUE ? out : null;
	}

	/**
	 * {@code v} has a whole path to {@code at}; null if it wasn't looked for, the ways that may be looked for this tick
	 * being spent ({@link TakeCover#spendPath}, shared with those going in out of the night).
	 */
	private static @Nullable Boolean reaches(Villager v, BlockPos at, long now) {
		if (!TakeCover.spendPath(now, false)) {
			return null;
		}
		Path path = v.getNavigation().createPath(at, 1);
		return path != null && path.canReach();
	}

	/** {@code who} is at {@code to}: within {@link #ARRIVED} across, and about its height. */
	private static boolean arrived(Entity who, BlockPos to) {
		return across(who.position(), Vec3.atBottomCenterOf(to)) < ARRIVED && Math.abs(who.getY() - to.getY()) < 2.0;
	}

	private static double across(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** What a neighbour of {@code v}'s within {@link #SPREAD}, in sight, is running from (not word they only heard); null if none is. */
	private static @Nullable Vec3 caught(ServerLevel level, Villager v) {
		for (Villager n : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(SPREAD), n -> n != v && n.isAlive())) {
			Fright f = FRIGHTS.get(n.getUUID());
			if (f != null && !f.cover() && !f.heard() && f.from() != null && n.distanceToSqr(v) < SPREAD * SPREAD && v.hasLineOfSight(n)) {
				return f.from();
			}
		}
		return null;
	}

	/** {@code v} doesn't run from monsters: it keeps a post or is fighting, or it's one of a camp's people and not timid. */
	public static boolean standsFirm(MinecraftServer server, Villager v) {
		if (Oddities.monstrous(v)) {
			// (one the symbiote has got into is the monster here: it hunts, it doesn't run)
			return true;
		}
		if (Bloodshed.routed(v)) {
			// (a guard whose band broke runs with the rest)
			return false;
		}
		if (NobleTyrants.levied(v)) {
			// (Andy's noble tyrant, q21) one of his last levy holds the gate
			return true;
		}
		if (Emergencies.standingAside(v) != null) {
			// (Andy, 2026-12-11: "if they dont step in, they get far away") a self-first guard staying out of a fight at the
			// people runs from it, as the frightened do, rather than stand by and watch
			return false;
		}
		if (BlastFright.standsGround(v) || Temperaments.fearless(v) && !NobleTyrants.shelters(v)) {
			// ((q21) under his law the women and children shelter, however brave)
			// (a guard, or one of the brave: TakeCover has the brave go at the monster)
			return true;
		}
		if (!(v instanceof Worker w) || w.factionId() < 0 || Temperaments.runs(v)) {
			return false;
		}
		Faction own = Factions.get(server, w.factionId());
		return own != null && own.is(FactionType.BARBARIAN);
	}

	/**
	 * The nearest monster it can see, close enough to frighten it; null if none. (0.6.4) A player changed into one of
	 * the Xeno-Band's aliens counts, unless {@code f}'s people saw them change ({@link Aliens}); (0.6.11) so does one in
	 * the symbiote's suit or walking as a shade, and a mob the symbiote has taken ({@link Oddities#monstrous}); (0.7.10) and a Z Fighter
	 * with a tail out, unless they have explained it to {@code v} ({@link Tails}). And an enemy's soldier marching on the town
	 * ({@link WarParties#againstSide}).
	 */
	static @Nullable LivingEntity monster(ServerLevel level, Villager v, Faction f) {
		LivingEntity best = null;
		// ((0.7.186) the brave hardly at all, the timid from farther: Temperaments)
		double range = Temperaments.frightRange(v, FRIGHT);
		double bestD = range * range;
		for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(range),
			m -> m != v && m.isAlive() && !sameSide(v, m) && !Downed.isDowned(m) && !Captives.bound(m) && !(m instanceof Mob k && knitting(k))
				&& !(m instanceof OwnableEntity o && o.getOwnerReference() != null)
				&& (m instanceof Mob mob && (frightful(mob) || Oddities.monstrous(mob) || WarParties.againstSide(level.getServer(), mob, f.id()))
				|| m instanceof ServerPlayer p && (Aliens.feared(p, f.id()) || Tails.feared(p, v))))) {
			double d = m.distanceToSqr(v);
			if (d < bestD && v.hasLineOfSight(m)) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	/** {@code m} is one of {@code v}'s own faction's people (a camp's raiders don't frighten its crew). */
	private static boolean sameSide(Villager v, LivingEntity m) {
		// (and a sellsword or creature its camp keeps: CampBeasts)
		return v instanceof Worker a && m instanceof Worker b && a.factionId() >= 0 && a.factionId() == b.factionId() || CampBeasts.spares(v, m);
	}

	/** A grave-gnawer lying where it fell, knitting its bones back together ({@link GraveGnawer#knitting}): not a danger till it's up. */
	static boolean knitting(Mob m) {
		return m instanceof GraveGnawer g && g.knitting();
	}

	static boolean frightful(Mob m) {
		if (Adventurers.is(m) && !Bloodshed.attacker(m)) {
			// Andy (2026-12-20, a new tavern: "noone is sitting, cooking, butchering, or doing anything but running around
			// scared"): a tavern's company has goblins and orcs in it, under the truce (Adventurers#spares), and every
			// villager there, the cook and the barkeep too, ran from them as from monsters, and the fright spread. One of the
			// company is no monster to anyone, unless it has just hurt someone.
			return false;
		}
		if (m instanceof Folk folk) {
			return Assault.attacker(folk) || folk.role() == Folk.BARBARIAN || folk.role() == Folk.CHIEF || Orcs.isOrc(folk);
		}
		if (Orcs.isOrc(m) || m instanceof Worker w && w.role() == Folk.CHIEF) {
			// (0.7.292) a camp's orc, an MCA villager now; (0.7.293) a barbarian chief
			return true;
		}
		// (Andy, 2026-11-23: "running from large animals") and whatever has just hurt someone, a beast as much as a
		// monster, and the big beasts on sight (Bloodshed)
		return m instanceof Enemy && !(m instanceof PatronChampion) || Vampires.exposed(m) || Bloodshed.attacker(m) || Bloodshed.feared(m);
	}

	static boolean unsafeForWork(LivingEntity who) {
		return scared(who.getUUID()) || FIGHT_UNTIL.containsKey(who.getUUID()) || who.hurtTime > 0
			|| who instanceof Mob mob && Comrades.target(mob) != null;
	}

	static void pauseWork(Villager v, long now) {
		if (FIGHT_UNTIL.put(v.getUUID(), now + HIDE_TICKS) == null) {
			WorkScenes.drop(v);
		}
	}

	/** People fighting each other, including player attacks, can be just as dangerous as a monster. */
	static void fight(ServerLevel level, LivingEntity victim, LivingEntity attacker, long now) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, victim.getBoundingBox().inflate(Bloodshed.WITNESS),
			v -> v.isAlive() && !v.isSleeping() && !Downed.isDowned(v))) {
			if (v != victim && v != attacker && !v.hasLineOfSight(victim) && !v.hasLineOfSight(attacker)) {
				continue;
			}
			pauseWork(v, now);
			if (v == attacker || Bloodshed.fighter(v) || McaCompat.isGuard(v) || standsFirm(level.getServer(), v)) {
				continue;
			}
			if (scared(v.getUUID())) {
				hold(v.getUUID(), now + HIDE_TICKS);
			} else {
				Vec3 danger = v == victim || v.distanceToSqr(attacker) < v.distanceToSqr(victim)
					? attacker.position() : victim.position();
				flee(level, v, frighten(level, v, danger, now, false));
			}
		}
	}

	/** (0.6.11) Something came down at {@code at} (a meteor, a star): it runs from the spot and hides a while. */
	public static void scare(ServerLevel level, Villager v, Vec3 at) {
		long now = level.getGameTime();
		if (!scared(v.getUUID())) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(away(level, v, at), null, now + HIDE_TICKS, at);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * (0.7.576) A blast went off at {@code at} (Andy: "all villager mobs and non guards should react by running away if
	 * they hear explosions (within 40 blocks)"): every villager within {@link BlastFright#HEAR} of it (the brave from
	 * nearer, the timid from farther: {@link Temperaments#frightRange}) who can see where it went off ({@link Sightlines#seesSource})
	 * runs from the spot and hides a while, unless it stands its ground ({@link BlastFright#standsGround}).
	 */
	static void blast(ServerLevel level, Vec3 at) {
		blast(level, at, BlastFright.HEAR);
	}

	/** The same for a loud noise heard {@code hear} blocks ({@link Uproar}: a gunshot, a monster's roar, a crash). */
	static void blast(ServerLevel level, Vec3 at, double hear) {
		long now = level.getGameTime();
		double most = hear * 1.5;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(most), Villager::isAlive)) {
			double range = Temperaments.frightRange(v, hear);
			if (v.distanceToSqr(at) > range * range || BlastFright.standsGround(v) || !Sightlines.seesSource(level, v, at, range)) {
				// (Andy, 2026-12-25: only a noise whose source they can see sends them running)
				continue;
			}
			Fright had = FRIGHTS.get(v.getUUID());
			if (had == null || had.cover()) {
				level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
			}
			Fright fright = new Fright(away(level, v, at), had != null ? had.child() : null,
				Math.max(had != null ? had.until() : 0L, now + Temperaments.hideTicks(v, HIDE_TICKS)), at);
			FRIGHTS.put(v.getUUID(), fright);
			flee(level, v, fright);
		}
	}

	/** (0.7.65) It hides at {@code to} (its home) until {@code until}, as from a monster: a war party is coming ({@link WarAlert}). */
	static void shelter(ServerLevel level, Villager v, BlockPos to, long until) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && !had.cover() && had.until() >= until) {
			return;
		}
		Fright fright = new Fright(had != null && !had.cover() ? had.to() : to, had != null ? had.child() : null, until);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * It runs for cover at {@code to} and stays there until {@code until}: a tornado bearing down ({@code Tornadoes}).
	 * Unlike {@link #shelter} the place is always the new one (whatever it was running from before, this is worse), and a
	 * child it was taking along still comes too.
	 */
	public static void takeCover(ServerLevel level, Villager v, BlockPos to, long until) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had == null || had.cover()) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(to, had != null ? had.child() : null, Math.max(until, had != null ? had.until() : 0L));
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * Andy (2026-11-27): a villager going in at night showed "Running scared" with its activity "rest", and nothing near it.
	 * It goes in out of the rain or the night ({@link TakeCover}) to {@code to}, and stays in until {@code until}. It isn't
	 * frightened: at night it walks ({@link #WALK}), in the rain it hurries ({@code hurry}), it doesn't cry out, and Jade
	 * says it's going home or sheltering ({@link NpcTasks}). A real fright it's already in stands; a monster that turns up
	 * frightens it at once ({@link #tick}).
	 */
	static void cover(ServerLevel level, Villager v, BlockPos to, long until, boolean hurry) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && (!had.cover() || had.until() >= until)) {
			return;
		}
		Fright fright = new Fright(had != null ? had.to() : to, had != null ? had.child() : null, until, true, hurry ? SPEED : WALK, null, false);
		FRIGHTS.put(v.getUUID(), fright);
		if (had == null) {
			// (only stays in longer if it was on its way already: the walk is kept up once a look by tick, which sees first
			// whether it got anywhere: headway)
			flee(level, v, fright);
		}
	}

	/**
	 * It takes fright from something at {@code from}: where it'll run (home if that's near and not toward it, else away),
	 * and with which child: its own if one is near (always), else now and then the nearest. {@code heard}: it caught the
	 * fright from a neighbour. Its way is looked for within the town's ways for this tick ({@link TakeCover#spendPath});
	 * past them it keeps on where it was already running, or (newly frightened) runs straight away from it, its way
	 * unchecked ({@link #headway} sees to one that gets nowhere; the game's search for that walk is held back if it fails,
	 * {@link WalkSearches}). Where it found it has no way to and nowhere else, it isn't sent there: it keeps on where it was
	 * running, or hides where it is.
	 */
	private static Fright frighten(ServerLevel level, Villager v, Vec3 from, long now, boolean heard) {
		// (one that found nowhere to run just now hides where it is: headway)
		boolean cornered = cornered(v, now), was = scared(v.getUUID());
		Fright had = FRIGHTS.get(v.getUUID());
		BlockPos running = was && had != null ? had.to() : null;
		if (!was) {
			// (it's running scared while its way is looked for, so the way may climb a ladder and open what's on it: Passages#passes)
			FRIGHTS.put(v.getUUID(), new Fright(v.blockPosition(), null, now + HIDE_TICKS, false, SPEED, from, heard));
		}
		BlockPos to = cornered ? v.blockPosition() : away(level, v, from);
		BlockPos danger = BlockPos.containing(from);
		Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
		if (home == null) {
			home = Optional.empty();
		}
		if (!cornered && home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)
			&& home.get().pos().distSqr(danger) > v.blockPosition().distSqr(danger)) {
			to = home.get().pos();
		}
		BlockPos den = cornered ? null : outOfDen(level, v, now);
		if (den != null) {
			// down in a speakeasy: up the ladder and out of it
			to = den;
		} else if (!cornered) {
			Boolean reaches = reaches(v, to, now);
			BlockPos reachable = null;
			if (reaches == Boolean.FALSE) {
				// (a tree, a wall or a cliff in the way, or the top of a trunk: somewhere it can get to instead, if there is one;
				// headway sees to one stuck all the same)
				reachable = reachableAway(v, from, now);
			}
			if (reachable != null) {
				to = reachable;
			} else if (reaches == Boolean.FALSE) {
				// (no way there, and none found elsewhere: not sent where it can't get to)
				boolean there = running != null
					&& (arrived(v, running) || across(v.position(), Vec3.atBottomCenterOf(running)) <= NEAR_SPOT);
				if (running != null && !running.equals(to) && !there) {
					// (still on its way to where it was running: it keeps on there, and isn't looked at again before
					// half its hiding is up, being away from its spot)
					to = running;
				} else {
					to = v.blockPosition();
					if (TakeCover.pathsLeft(now, false)) {
						// (looked everywhere it might, not cut short: nowhere to go, it hides where it is, with no more looks
						// for elsewhere a while. Cut short, it hides there this look and looks again the next, within the
						// shared budget, so a monster closing in isn't waited out standing still.)
						corner(STALLS.computeIfAbsent(v.getUUID(), k -> new Stall()), now);
					}
				}
			} else if (reaches == null && running != null) {
				// (no more ways looked for this tick: it keeps running where it was)
				to = running;
			}
		}
		UUID child = null;
		if (!v.isBaby()) {
			Villager own = ownChild(level, v);
			if (own != null) {
				child = own.getUUID();
			} else if (level.getRandom().nextFloat() < TAKE_CHILD) {
				Villager c = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(FRIGHT), x -> x.isAlive() && x.isBaby()).stream()
					.min((a, b) -> Double.compare(a.distanceToSqr(v), b.distanceToSqr(v))).orElse(null);
				child = c == null ? null : c.getUUID();
			}
		}
		if (!was) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(to, child, now + Temperaments.hideTicks(v, HIDE_TICKS), false, SPEED, from, heard);
		FRIGHTS.put(v.getUUID(), fright);
		return fright;
	}

	/** {@code v}'s own child (MCA's family tree) within {@link #OWN_CHILD}, the nearest; null if none (or without MCA). */
	static @Nullable Villager ownChild(ServerLevel level, Villager v) {
		if (v.isBaby()) {
			return null;
		}
		UUID id = v.getUUID();
		Villager best = null;
		double bestD = OWN_CHILD * OWN_CHILD;
		for (Villager c : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(OWN_CHILD), x -> x.isAlive() && x.isBaby() && !Downed.isDowned(x))) {
			double d = c.distanceToSqr(v);
			if (d < bestD && McaCompat.parents(c).contains(id)) {
				bestD = d;
				best = c;
			}
		}
		return best;
	}

	private static void flee(ServerLevel level, Villager v, Fright fright) {
		if (!fright.cover()) {
			// running for its life: it sprints (and so does the child it takes)
			Emergencies.hurry(v);
		}
		Stall s = STALLS.computeIfAbsent(v.getUUID(), k -> new Stall());
		if (fright.child() != null && level.getEntity(fright.child()) instanceof Villager c && c.isAlive()) {
			if (!fright.cover()) {
				Emergencies.hurry(c);
			}
			Fright own = FRIGHTS.get(c.getUUID());
			if (own != null) {
				// (the child runs its own way: one goal, not the parent going between its own spot and the child, its way asked
				// for at each turn. Frightened, the child is followed to where it's running, and they hide there together; only
				// going in, the child goes its own way in, and the parent runs its own way)
				fright = new Fright(own.cover() ? fright.to() : own.to(), null, fright.until(), fright.cover(), fright.speed(), fright.from(), fright.heard());
				FRIGHTS.put(v.getUUID(), fright);
			} else if (walkFailed(v, s, c.getUUID())) {
				// (no way to the child: it goes on without it, rather than ask for the same way again and again)
				fright = new Fright(fright.to(), null, fright.until(), fright.cover(), fright.speed(), fright.from(), fright.heard());
				FRIGHTS.put(v.getUUID(), fright);
			} else if (v.distanceToSqr(c) > 4.0) {
				if (!walkingTo(v, c, fright.speed())) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(c, false), fright.speed(), 1);
				}
				s.sent = c.getUUID();
				return;
			} else if (!arrived(c, fright.to()) && walkFailed(c, s.child(c.getUUID()), fright.to())) {
				// (the child can't get there: it's left, rather than its way asked for again and again)
				fright = new Fright(fright.to(), null, fright.until(), fright.cover(), fright.speed(), fright.from(), fright.heard());
				FRIGHTS.put(v.getUUID(), fright);
			} else {
				walk(c, s.child(c.getUUID()), fright.to(), fright.speed());
			}
		}
		walk(v, s, fright.to(), fright.speed());
	}

	/**
	 * {@code who} walks to {@code to} at {@code speed}: not set again if that's its walk already (nothing new to look for),
	 * nor if it's the walk the game just gave up on ({@link #walkFailed}: {@link #headway} sees to that one), nor if it's
	 * there already with no other walk. {@code s}, its stall (a child's, of the one taking it along), notes where it was sent.
	 */
	private static void walk(LivingEntity who, Stall s, BlockPos to, float speed) {
		if (arrived(who, to) && !who.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
			// (there: the game's note that it couldn't reach it may still be set, the spot's own block being no floor)
			s.sent = null;
			return;
		}
		if (walkFailed(who, s, to)) {
			return;
		}
		s.sent = to;
		if (!walkingTo(who, to, speed)) {
			BehaviorUtils.setWalkAndLookTargetMemories(who, to, speed, 1);
		}
	}

	/** {@code who}'s walk is to {@code target} (a block, or that entity) at {@code speed} already. */
	static boolean walkingTo(LivingEntity who, Object target, float speed) {
		Optional<WalkTarget> walk = who.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET);
		if (walk == null || walk.isEmpty() || walk.get().getSpeedModifier() != speed) {
			return false;
		}
		PositionTracker at = walk.get().getTarget();
		return target instanceof Entity e ? at instanceof EntityTracker t && t.getEntity() == e
			: at instanceof BlockPosTracker && at.currentBlockPosition().equals(target);
	}

	/**
	 * The game gave up on {@code who}'s walk to {@code target} (a spot, or a child's UUID), last sent there by {@link #walk}:
	 * MoveToTargetSink found no whole way there (it sets {@code CANT_REACH_WALK_TARGET_SINCE}, and only a way that reaches, or
	 * getting there, clears it; MCA clears it too when the walk is to somewhere else), walked as far as it could, and erased
	 * the walk ({@code WALK_TARGET}). Set again, the same way would be searched for again at once, and fail again.
	 */
	private static boolean walkFailed(LivingEntity who, Stall s, Object target) {
		return target.equals(s.sent) && !who.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)
			&& who.getBrain().hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
	}

	/** {@code v} stops walking to {@code to}, if that's where it was going (a spot it gave up on: {@link #headway}). */
	private static void stopWalkTo(Villager v, BlockPos to) {
		Optional<WalkTarget> walk = v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET);
		if (walk != null && walk.isPresent() && walk.get().getTarget() instanceof BlockPosTracker && walk.get().getTarget().currentBlockPosition().equals(to)) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
		}
	}

	/** A spot on the ground {@link #RUN} blocks from {@code monster}, the way {@code v} already is from it. */
	public static BlockPos away(ServerLevel level, Villager v, Vec3 monster) {
		Vec3 off = v.position().subtract(monster).multiply(1.0, 0.0, 1.0);
		if (off.lengthSqr() < 1.0E-3) {
			off = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 to = v.position().add(off.normalize().scale(RUN));
		int x = (int)Math.floor(to.x), z = (int)Math.floor(to.z);
		// (0.7.84) on the ground about its own height, not the roof over it (running at a roof, they piled up in the
		// nooks under it, and then were shut in: ShutIn)
		BlockPos ground = Construction.standable(level, new BlockPos(x, v.getBlockY(), z), 3);
		if (Math.abs(ground.getY() - v.getBlockY()) <= ShutIn.DROP) {
			return ground;
		}
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	// ---- what chores ask ------------------------------------------------------------------------------------------------

	/**
	 * {@code who} has a fight or a monster on its hands: a foe it's on (MCA's people keep theirs in the brain, not as a target:
	 * {@link Comrades#target}), a blow just taken, a fright, or a monster within {@link #THREAT} in sight. Whatever chore it's
	 * at (burying the dead, carrying them) is put down: the dead can wait.
	 */
	static boolean threatened(Mob who) {
		if (Comrades.target(who) != null || who.hurtTime > 0 || Downed.isDowned(who)) {
			return true;
		}
		if (who instanceof Villager v && (scared(v.getUUID()) || McaCompat.panicking(v))) {
			return true;
		}
		return dangerNear(who, THREAT);
	}

	/** A monster (or anything that has just hurt someone) within {@code range} of {@code who}, that it can see. */
	static boolean dangerNear(Mob who, double range) {
		if (!(who.level() instanceof ServerLevel level)) {
			return false;
		}
		int town = townOf(level, who, who.blockPosition());
		for (Mob m : level.getEntitiesOfClass(Mob.class, who.getBoundingBox().inflate(range), m -> m != who && m.isAlive() && !Downed.isDowned(m) && !knitting(m)
			&& menace(level, who, town, m))) {
			if (who.hasLineOfSight(m)) {
				return true;
			}
		}
		return false;
	}

	/** A monster (or anything that has just hurt someone) within {@code range} of {@code at} on or near the surface. */
	static boolean dangerAt(ServerLevel level, BlockPos at, double range) {
		int town = townOf(level, null, at);
		return !level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(range, 12.0, range),
			m -> m.isAlive() && !Downed.isDowned(m) && menace(level, null, town, m) && AlarmBells.aboveGround(level, at, m)).isEmpty();
	}

	/** The faction {@code who} belongs to (one of a realm's people), else the one whose law holds at {@code at}; -1 for none. */
	private static int townOf(ServerLevel level, @Nullable Mob who, BlockPos at) {
		if (who instanceof Worker w && w.factionId() >= 0) {
			return w.factionId();
		}
		Faction f = Theft.lawAt(level, at);
		return f != null ? f.id() : -1;
	}

	/**
	 * {@code m} is a danger to the town's people (to {@code to}, if given: not one of its own side; {@code town} the faction
	 * they're of). An enemy's soldier marching on them is (Andy, 2026-12-11: the whole village stood looking at the ground,
	 * burying and mourning, while Selholm's enemies fought in its streets: their soldiers are MCA villagers, never counted).
	 */
	private static boolean menace(ServerLevel level, @Nullable Mob to, int town, Mob m) {
		if (m instanceof Villager) {
			// (and a Hollow fighting: hit-back pick a3)
			return WarParties.againstSide(level.getServer(), m, town) || HollowCaptains.is(m) && frightful(m);
		}
		if (m instanceof IronGolem) {
			return false;
		}
		return (frightful(m) || Oddities.monstrous(m)) && !(to instanceof Villager v && sameSide(v, m));
	}

	// ---- the cry: word of an attack passed from person to person -----------------------------------------------------

	/** {@code who} has had word of an attack on the town and is about it (hiding, or turning out for it). */
	static boolean alarmed(Entity who) {
		return WORD.containsKey(who.getUUID());
	}

	/**
	 * {@code crier} (struck by {@code foe}, or who saw someone struck) cries out that the town is attacked, and the word
	 * goes round ({@link #word}). Only in a settlement (not a camp's: a camp has {@link CampAlarm}), and only once per
	 * attack: a cry near one already going joins it.
	 */
	static void cry(ServerLevel level, LivingEntity crier, LivingEntity foe) {
		if (WORD.containsKey(crier.getUUID()) || !townsfolk(crier) || level != Factions.level(level.getServer())) {
			return;
		}
		long now = level.getGameTime();
		Attack attack = null;
		for (Attack a : ATTACKS) {
			if (a.at.distSqr(crier.blockPosition()) <= GATHER * GATHER) {
				attack = a;
				break;
			}
		}
		if (attack == null) {
			Faction f = Factions.around(level.getServer(), level, crier.blockPosition(), WATCHED);
			if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
				return;
			}
			attack = new Attack(foe.blockPosition(), f.id(), WarAlert.findBell(level, f.seat()), now);
			ATTACKS.add(attack);
			AlarmBells.alarm(level, f, foe);
		}
		attack.seen = now;
		raise(level, crier, attack, now, "cry");
	}

	/** The cries kept: the word passed on, the bell rung, the hiding kept up, and an attack that's over stood down. */
	private static void word(ServerLevel level, long now) {
		int raised = 0;
		List<Map.Entry<UUID, Word>> due = new ArrayList<>();
		for (Map.Entry<UUID, Word> e : WORD.entrySet()) {
			if (e.getValue().passAt <= now) {
				due.add(e);
			}
		}
		for (Map.Entry<UUID, Word> e : due) {
			e.getValue().passAt = Long.MAX_VALUE;
			if (raised < MOST_RAISED && level.getEntity(e.getKey()) instanceof LivingEntity crier && crier.isAlive() && !Downed.isDowned(crier)) {
				raised += hear(level, crier.position(), SHOUT, e.getValue().attack, now, MOST_RAISED - raised);
			}
		}
		for (Iterator<Attack> it = ATTACKS.iterator(); it.hasNext(); ) {
			Attack a = it.next();
			if (!level.isPositionEntityTicking(a.at)) {
				// (nobody's near to see it: it's dropped, and cried again if it comes to it)
				it.remove();
				drop(level, a, false);
				continue;
			}
			if (now % (EVERY * 2) == 0 && dangerAt(level, a.at, GATHER)) {
				a.seen = now;
			}
			if (now - a.seen > CALM_TICKS) {
				it.remove();
				drop(level, a, true);
				continue;
			}
			if (a.bell != null && now - a.rang >= BELL_EVERY) {
				// (its sound only: a swung bell sends vanilla villagers to hide, and calls the raid's end too soon)
				a.rang = now;
				level.playSound(null, a.bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 0.9F);
				raised += hear(level, Vec3.atCenterOf(a.bell), BELL_HEARD, a, now, Math.max(0, MOST_RAISED - raised));
			}
		}
		// (each with the word keeps at it: the hiding stay hidden while the monsters are about, the guards stay on them)
		for (Iterator<Map.Entry<UUID, Word>> it = WORD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Word> e = it.next();
			Word w = e.getValue();
			if (w.until < now || !ATTACKS.contains(w.attack)) {
				it.remove();
				continue;
			}
			if (now % (EVERY * 4) == 0 && level.getEntity(e.getKey()) instanceof Mob mob && mob.isAlive()) {
				w.until = Math.max(w.until, now + HIDE_TICKS);
				answer(level, mob, w.attack, now);
			}
		}
	}

	/**
	 * Everyone of the town within {@code range} of {@code at} who hasn't the word yet and hears it gets it (at most {@code most}).
	 * Andy (2026-12-25, a cellar full of townsfolk hiding from nothing he could see): a cry or the bell is heard only as far as
	 * the walls and ground between let it through ({@link Sightlines#hears}), so it doesn't run down into every cellar.
	 */
	private static int hear(ServerLevel level, Vec3 at, double range, Attack attack, long now, int most) {
		int raised = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(range),
			e -> e.isAlive() && !WORD.containsKey(e.getUUID()) && e.distanceToSqr(at) <= range * range && (e instanceof IronGolem || townsfolk(e)))) {
			if (raised >= most) {
				break;
			}
			if (!Sightlines.hears(level, e, at, range)) {
				continue;
			}
			raise(level, e, attack, now, "pass");
			raised++;
		}
		return raised;
	}

	/** {@code who} has the word: it wakes, cries it ({@code key}: "cry" or "pass"; a golem never speaks), and answers it. */
	private static void raise(ServerLevel level, LivingEntity who, Attack attack, long now, String key) {
		WORD.put(who.getUUID(), new Word(attack, now + PASS_MIN + level.getRandom().nextInt(PASS_MAX - PASS_MIN + 1), now + WORD_TICKS));
		if (who.isSleeping()) {
			who.stopSleeping();
		}
		if (!(who instanceof IronGolem) && !who.isBaby()) {
			Speech.say(level, who, Component.translatable("talk.jaymoskingdoms.attack_alarm." + key + "." + level.getRandom().nextInt("cry".equals(key) ? CRY_LINES : PASS_LINES)),
				Speech.RED, SHOUT * 2.0);
			if (who instanceof Villager) {
				level.playSound(null, who.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.2F);
			}
		}
		if (who instanceof Mob mob) {
			answer(level, mob, attack, now);
		}
	}

	/**
	 * What {@code mob}, with the word, does: a guard or a golem turns on the monster nearest it; the brave go to where it
	 * was cried (and at any monster they see there, {@link TakeCover}); everyone else goes home and stays in (or, with no
	 * home near, away from it), a parent with their child.
	 */
	private static void answer(ServerLevel level, Mob mob, Attack attack, long now) {
		if (Downed.isDowned(mob) || mob.isPassenger() || mob.isLeashed() || Bloodshed.routed(mob)) {
			return;
		}
		if (mob instanceof IronGolem || Downed.isGuard(mob)) {
			if (Comrades.target(mob) == null) {
				LivingEntity foe = nearestMenace(level, mob, AlarmBells.HOSTILE_NEAR);
				if (foe != null) {
					AlarmBells.turnOn(mob, foe);
				}
			}
			return;
		}
		if (!(mob instanceof Villager v) || standsFirm(level.getServer(), v) && !Temperaments.fearless(v)) {
			return;
		}
		if (Temperaments.fearless(v) && !v.isBaby() && !NobleTyrants.shelters(v)) {
			Faction f = Factions.get(level.getServer(), attack.faction);
			if (Comrades.target(v) == null && (f == null || monster(level, v, f) == null) && !v.blockPosition().closerThan(attack.at, BRAVE_NEAR)
				&& !walkingTo(v, attack.at, SPEED) && !WalkSearches.failedLately(v, attack.at, now)) {
				// (not on its way there already, nor just found no way there: either way no fresh search asked for)
				BehaviorUtils.setWalkAndLookTargetMemories(v, attack.at, SPEED, 2);
			}
			return;
		}
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && !had.cover() && had.from() != null && had.until() - now > HIDE_TICKS / 2) {
			// (already running from one it saw: that comes first)
			return;
		}
		BlockPos to = null;
		Optional<GlobalPos> home = McaCompat.home(v);
		if (home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), SHELTER_HOME)) {
			to = home.get().pos();
		}
		if (to == null) {
			to = away(level, v, Vec3.atCenterOf(attack.at));
		}
		shelter(level, v, to, now + Temperaments.hideTicks(v, HIDE_TICKS));
		if (!v.isBaby() && (had == null || had.child() == null)) {
			Fright hiding = FRIGHTS.get(v.getUUID());
			Villager own = ownChild(level, v);
			if (hiding != null && own != null) {
				// (a parent goes for their own child first, always)
				FRIGHTS.put(v.getUUID(), new Fright(hiding.to(), own.getUUID(), hiding.until(), hiding.cover(), hiding.speed(), hiding.from(), hiding.heard()));
			}
		}
	}

	/** The monster nearest {@code mob} within {@code range} that's a danger to the town and in sight; null if none. */
	private static @Nullable LivingEntity nearestMenace(ServerLevel level, Mob mob, double range) {
		LivingEntity best = null;
		double bestD = range * range;
		int town = townOf(level, mob, mob.blockPosition());
		for (Mob m : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(range),
			m -> m.isAlive() && !Downed.isDowned(m) && menace(level, mob, town, m) && !Senses.ignored(mob, m) && mob.hasLineOfSight(m))) {
			double d = m.distanceToSqr(mob);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	/** An attack's over (or out of reach): the word is dropped, and if it's over the one nearest where it started says so. */
	private static void drop(ServerLevel level, Attack attack, boolean over) {
		Villager speaker = null;
		double best = Double.MAX_VALUE;
		for (Iterator<Map.Entry<UUID, Word>> it = WORD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Word> e = it.next();
			if (e.getValue().attack != attack) {
				continue;
			}
			it.remove();
			if (over && level.getEntity(e.getKey()) instanceof Villager v && v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && !v.isSleeping()) {
				double d = v.distanceToSqr(Vec3.atCenterOf(attack.at));
				if (d < best) {
					best = d;
					speaker = v;
				}
			}
		}
		if (speaker != null) {
			Speech.say(level, speaker, Component.translatable("talk.jaymoskingdoms.attack_alarm.over." + level.getRandom().nextInt(OVER_LINES)), Speech.GOLD, SHOUT * 2.0);
		}
	}

	/** One of a settlement's people who'd cry an attack: a villager (MCA's too) or our folk, not an attacker or a war party's soldier. */
	private static boolean townsfolk(LivingEntity e) {
		return FireAlarm.townsfolk(e);
	}
}
