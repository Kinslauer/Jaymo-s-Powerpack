package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Grounded;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.faith.Services;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.9) Villagers keep a day, not just wander. Each one free of work (a realm's townsfolk, MCA's too; anyone with a
 * trade only outside working hours) now and then takes up something that fits the hour, walks there and stays a while:
 * <ul>
 * <li>dawn: fetching water at the pond or river, tending the flowers and the compost;</li>
 * <li>by day: gathering at the bell for the market, calling on a neighbour for a chat, a stroll round the outskirts,
 * the garden; children play chase with one another;</li>
 * <li>evening: sitting round a campfire (the bell if there's none), heading home early, a last chat.</li>
 * </ul>
 * Night is MCA's (they sleep). Anyone afraid, fighting, talking to a player, at work, on guard or playing tag is left be.
 * (0.7.175) A realm's ruler and guards join in on their hours off ({@link Rulers#offDuty}).
 */
public final class Routines {
	/** How often routines are thought about (ticks); how far from a seat its villagers are looked at; how far landmarks are sought. */
	static final int EVERY = 20;
	public static final double WATCHED = 96.0;
	static final int LANDMARK_RANGE = 40;
	/** How often a settlement's landmarks are looked for again (ticks). */
	static final long LANDMARK_TICKS = 6000L;
	/**
	 * The chance each think that an idle villager takes something up: about five seconds between one thing and the next (Andy,
	 * 2026-12-15, the NPC pace picks, w1: "the next errand within about 5 s"; it was twenty, filled by MCA's idling).
	 */
	static final float START_CHANCE = 0.2F;
	/** How long they stay at it once there (ticks), and the longest they try to get there. */
	static final int LINGER_MIN = 300, LINGER_MORE = 500, TRAVEL_TICKS = 900;
	/** How close is there; their pace walking, and children's running. */
	static final int ARRIVE = 2;
	static final float WALK = 0.55F, RUN = 0.8F;
	/** While at it, the chance each think that they say something (heard this far), or do the thing (a swing, a splash). */
	static final float SAY_CHANCE = 0.03F, ACT_CHANCE = 0.25F;
	static final double SPEECH_RANGE = 12.0;
	/** How far they go calling on someone; how far a stroll takes them from the seat. */
	static final double CALL_RANGE = 32.0;
	static final int STROLL_MIN = 18, STROLL_MORE = 22;
	/** Points tried for a stroll's open ground before giving it up. */
	static final int STROLL_TRIES = 4;
	/** Children playing chase: a tag is this close; the runner darts this far. */
	static final double CHASE_REACH = 1.4;
	static final int DART = 6;
	/** (0.6.9) Hide and seek: the seeker counts this long (ticks), hiders go this far; found this close. */
	static final int SEEK_COUNT = 100, HIDE_FAR = 14;
	static final double FOUND = 2.0;
	/** (0.6.9) Housework is sought this near their bed; a stranger is eyed from this far; animals and strangers are sought this far from the seat. */
	static final int CHORE_REACH = 6;
	static final double WATCH_FROM = 5.0, OTHERS_RANGE = 48.0;
	/** (0.6.9) Lunchtime, by the time of day. */
	static final long LUNCH_FROM = 5000L, LUNCH_TO = 7000L;
	/** (0.6.9) A stranger is anyone with less reputation than this with the realm. */
	static final int STRANGER_REP = 50;
	/** (l2) A lumberjack's woodpile this near home is where firewood is bought (blocks). */
	static final double PILE_REACH = 64.0;
	/**
	 * ({@link Surroundings}) The share of free villagers' picks taken from what they've seen round them (the rest are the
	 * hour's pastimes, as ever); how much a bite found takes off hunger; how far they step from a danger, and how long they keep
	 * away.
	 */
	static final float SCAN_SHARE = 0.6F, FORAGE_FILL = 35F;
	static final int SHY_FAR = 7, SHY_LINGER = 80, FORAGE_LINGER = 40;
	/** Lines each routine has (lang {@code routine.jaymoskingdoms.<kind>.N}). */
	static final int LINES = 4;
	/** (b2) A stopped errand is gone back to within this long (ticks); they think this long first. */
	static final long CUT_KEEP = 2400L;
	static final int RESUME_PAUSE = 50;
	/** (g2) A place this near one that couldn't be got to is passed over too (blocks). */
	static final double TRIED_NEAR = 6.0;
	/** Working hours, by the time of day: anyone with a trade is at it then (vanilla's schedule). */
	public static final long WORK_FROM = 2000L, WORK_TO = 9000L, EVENING = 9000L, NIGHT = 12000L;

	enum Kind {
		WATER, GARDEN, MARKET, CHAT, STROLL, FIRE, HOME, PLAY,
		/** (0.6.9) housework by their bed (barrel, chest, oven, table, cauldron, loom), reading at a lectern, sweeping the doorstep, lunch. */
		CHORES, READ, SWEEP, LUNCH,
		/** (0.6.9) calling on a tradesperson at their work, seeing to the animals, eyeing a stranger, dancing round the fire. */
		SHOP, ANIMALS, WATCH, DANCE,
		/** (0.6.9) children: hide and seek, skipping stones, tagging along after a grown-up. */
		HIDE, STONES, TAGALONG,
		/** a drink when they're thirsty ({@link Needs}): a water cauldron by their bed, the tavern, open water. */
		DRINK,
		/**
		 * ({@link Surroundings}) a bite of something they saw (berries on a bush or a vine, a slice of cake, food lying on the
		 * ground), shutting a door left open at dusk, stepping away from a fire or a monster they saw.
		 */
		FORAGE, SHUT, SHY,
		/** ({@link DayPlans}, r10) a prayer at the realm's temple, for the devout and the clerics. */
		PRAY,
		/** ({@link ErrandWork}, e3) what they bought at the market carried home in hand and put in the chest by their bed. */
		CARRY,
		/**
		 * ({@link HomeErrands}, n1 to n7) firewood fetched and stacked by the stove; washing scrubbed at the water, then hung on a
		 * fence by the house; something taken to a friend; a call on someone hurt, ill or old; a small repair by the house; the
		 * dusk round; a child helping a parent.
		 */
		FIREWOOD, WASH, HANG, GIFT, VISIT, MEND, DUSK, HELP,
		/** ({@link Querns}, m3) a little of the town's spare wheat ground at the hand quern at home, the flour put by. */
		QUERN;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private static final class Doing {
		final Kind kind;
		BlockPos to;
		/** What they're about: the water, the flower, the fire. */
		@Nullable BlockPos at;
		/** (a drink) parched past caring: foul water, drunk all the same. */
		boolean desperate;
		/** Whom they're with (a chat, a game of chase). */
		@Nullable Villager with;
		/** Chasing (not running), playing chase. */
		boolean chaser;
		/** (0.6.9) Whom (or what) they're about, not sharing it: a tradesperson, an animal, a stranger, a grown-up to tag along after. */
		@Nullable Entity other;
		long started;
		long arrived = -1L;
		final int linger;
		/** (g5) How long they have to get there (ticks), from the distance. */
		int travel = TRAVEL_TICKS;
		/** (g2) Places tried for it that couldn't be got to. */
		@Nullable Set<BlockPos> tried;
		/** (b2) Picked up again after being stopped: stood thinking till this tick. */
		long resumeAt = -1L;
		/** (e3) What they bought, carried home in hand. */
		ItemStack carried = ItemStack.EMPTY;
		/** (e2, e4) Acts at it so far. */
		int acts;
		/** (n3) Whom it's for. */
		@Nullable Villager recipient;
		/** (n5) The repair. */
		HomeErrands.@Nullable Mend mend;
		/** (n2) The washing's colour. */
		net.minecraft.world.item.DyeColor colour = net.minecraft.world.item.DyeColor.WHITE;
		/** (w2) A market errand that is bell time's: at the bell, a word, the stalls or a seat ({@link BellTime}). */
		boolean bell;

		Doing(Kind kind, BlockPos to, long now, int linger) {
			this.kind = kind;
			this.to = to;
			this.started = now;
			this.linger = linger;
		}
	}

	private record Landmarks(List<BlockPos> water, List<BlockPos> garden, List<BlockPos> fires, long at) {
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();
	/** (b2) What each was about when it was stopped, and when. */
	private record Cut(Doing doing, long at) {
	}

	private static final Map<UUID, Cut> CUT = new HashMap<>();
	/** (w2) Those who take up the next thing at their next think, without waiting on the dice ({@link #soon}). */
	private static final java.util.Set<UUID> SOON = new java.util.HashSet<>();
	private static final Map<Integer, Landmarks> LANDMARKS = new HashMap<>();

	private Routines() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Routines::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOING.clear();
			CUT.clear();
			SOON.clear();
			LANDMARKS.clear();
		});
	}

	/** {@code v} is about one of its routines just now. */
	public static boolean busy(Villager v) {
		return DOING.containsKey(v.getUUID());
	}

	/** (w2) {@code v} takes up the next thing at their next think ("then walk off with a purpose"). */
	static void soon(Villager v) {
		SOON.add(v.getUUID());
	}

	/** (w2) {@code v}'s errand is done with (gone into a talk at the bell, which has them now): struck off the day's plan. */
	static void release(ServerLevel level, Villager v) {
		Doing d = DOING.remove(v.getUUID());
		if (d == null) {
			return;
		}
		pocket(level, v, d);
		if (d.bell) {
			BellTime.left(v);
		}
		if (DayPlans.keeps(v)) {
			DayPlans.finished(v, d.kind, Royals.timeOfDay(level));
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		// (a farmstead's household too, its own little town: Steadings)
		for (Faction f : Steadings.withAll(server)) {
			if (f.fallen() || !Steadings.lived(f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			Landmarks marks = LANDMARKS.get(f.id());
			if (marks == null || now - marks.at() >= LANDMARK_TICKS) {
				marks = landmarks(level, f.seat(), now);
				LANDMARKS.put(f.id(), marks);
			}
			List<Villager> folk = Steadings.folk(level, f, WATCHED);
			for (Villager v : folk) {
				Doing d = DOING.get(v.getUUID());
				if (d != null && Neighbours.passing(v)) {
					// ((t1) stopped for a word in passing: what they were on their way to waits, the time to get there with it)
					d.started += EVERY;
					continue;
				}
				if (!free(v, t)) {
					if (d != null && d.bell) {
						BellTime.left(v);
					}
					if (d != null) {
						DOING.remove(v.getUUID());
						pocket(level, v, d);
						cut(level, v, d, t, now);
					}
					continue;
				}
				if (d == null && resume(level, v, t, now)) {
					continue;
				}
				if (d == null) {
					// (not while it's seeing to its room, Homemaking, or taking a plea to its ruler, Pleas; a step of the day's plan
					// that's due is thought of every think, DayPlans)
					boolean due = DayPlans.keeps(v) && DayPlans.hasDue(level, v, folk, t);
					// ((w2) straight from the bell, or a talk there, on to the next thing: BellTime)
					boolean soon = SOON.remove(v.getUUID());
					// (nor while they walk to where they're spending the evening: EveningRoutines)
					if (t < NIGHT && !Homemaking.busy(v) && !Pleas.pleading(v) && !EveningRoutines.underway(v) && (due || soon || level.getRandom().nextFloat() < Needs.startChance(v))) {
						start(level, f, marks, v, folk, t, now);
					}
				} else if (!step(level, f, marks, v, d, now) || t >= NIGHT) {
					DOING.remove(v.getUUID(), d);
					if (d.bell) {
						BellTime.left(v);
					}
					pocket(level, v, d);
					// (done, or it couldn't be: struck off the day's plan; one cut short above isn't, and is gone back to, r12)
					if (DayPlans.keeps(v)) {
						DayPlans.finished(v, d.kind, t);
					}
				}
			}
		}
		// ((w2) bell time runs longer: a wait for a word, then the stalls: BellTime)
		DOING.values().removeIf(d -> now - d.started > d.travel + LINGER_MIN + LINGER_MORE + 200 + (d.bell ? 2000 : 0));
		CUT.values().removeIf(c -> now - c.at() > CUT_KEEP);
	}

	/** (g1, g5) {@code v} sets out on {@code d}: the time it has from the distance, its walk, a clean slate for its headway. */
	private static void begin(Villager v, Doing d, float speed) {
		d.travel = Courses.travel(v, d.to);
		DOING.put(v.getUUID(), d);
		Courses.fresh(v);
		// ((h1) the thing for it in hand from the moment they set off: ErrandWork)
		ErrandWork.hold(v, inHand(d));
		walk(v, d.to, speed);
	}

	/** (h1) What {@code d} is done with: the tool for a repair, what they carry, else the errand's own thing. */
	private static net.minecraft.world.item.@Nullable Item inHand(Doing d) {
		if (d.mend != null) {
			return d.mend.tool();
		}
		if (d.kind == Kind.WASH || d.kind == Kind.HANG) {
			return net.minecraft.world.item.Items.CARPET.pick(d.colour);
		}
		return !d.carried.isEmpty() ? d.carried.getItem() : ErrandWork.prop(d.kind);
	}

	/** (n7) {@code child}, called in at dusk: home, whatever they were at. */
	static void callHome(ServerLevel level, Villager child) {
		GlobalPos home = McaCompat.home(child).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return;
		}
		Doing was = DOING.remove(child.getUUID());
		if (was != null && was.with != null) {
			// (a game's over when one of them is called in)
			DOING.remove(was.with.getUUID());
		}
		CUT.remove(child.getUUID());
		Doing d = new Doing(Kind.HOME, Construction.standable(level, home.pos(), 3), level.getGameTime(), LINGER_MIN);
		// ((s4) called home, a child walks: Andy's pace picks, 2026-12-15)
		begin(child, d, WALK);
	}

	/** {@code d}, now carrying {@code stack}. */
	private static Doing carrying(Doing d, ItemStack stack) {
		d.carried = stack;
		return d;
	}

	/** (e3) Whatever {@code d} had them carrying, should it end short of home, goes in their pockets. */
	private static void pocket(ServerLevel level, Villager v, Doing d) {
		if (!d.carried.isEmpty()) {
			if (!NpcPockets.give(level, v, d.carried)) {
				net.minecraft.world.level.block.Block.popResource(level, v.blockPosition(), d.carried);
			}
			d.carried = ItemStack.EMPTY;
		}
	}

	/** ({@link ErrandWork}, h2) The errand {@code v} is about just now, or null. */
	static @Nullable Kind kindOf(Villager v) {
		Doing d = DOING.get(v.getUUID());
		return d == null ? null : d.kind;
	}

	/**
	 * (b2) {@code d} was broken off (a talk, a hail, a fright, a blow, a meal). Done enough of it, it counts as done; else it's
	 * kept a while to go back to. (b3) Stopped by a talk, they say where they were off to.
	 */
	private static void cut(ServerLevel level, Villager v, Doing d, long t, long now) {
		if (d.arrived >= 0 && now - d.arrived >= d.linger / 2) {
			if (DayPlans.keeps(v)) {
				DayPlans.finished(v, d.kind, t);
			}
			return;
		}
		if (d.kind == Kind.PLAY || d.kind == Kind.HIDE || d.kind == Kind.SHY || d.kind == Kind.CARRY || d.kind == Kind.GIFT || d.kind == Kind.HANG
			|| d.kind == Kind.HELP) {
			return;
		}
		CUT.put(v.getUUID(), new Cut(d, now));
		if (McaCompat.busy(v) || Approaches.talking(v) || Quests.listening(v)) {
			Speech.say(level, v, where(d.kind), Speech.WHITE, SPEECH_RANGE);
		}
	}

	/**
	 * (b2) Free again within {@link #CUT_KEEP} of being stopped, and it still makes sense (the one they were with, or after, is
	 * still about; it isn't night): a moment's thought, "Now, where was I...", and back to it. True if they went back to it.
	 */
	private static boolean resume(ServerLevel level, Villager v, long t, long now) {
		Cut c = CUT.remove(v.getUUID());
		if (c == null || now - c.at() > CUT_KEEP || t >= NIGHT || Homemaking.busy(v) || Pleas.pleading(v)) {
			return false;
		}
		Doing d = c.doing();
		if (d.with != null && (!d.with.isAlive() || d.with.distanceToSqr(v) > CALL_RANGE * CALL_RANGE || !free(d.with, t))
			|| d.other != null && (!d.other.isAlive() || d.other.level() != level || d.other.distanceToSqr(v) > OTHERS_RANGE * OTHERS_RANGE)) {
			return false;
		}
		RandomSource random = level.getRandom();
		if (!Pondering.pondering(v)) {
			Chats.emote(level, v, Chats.Emote.LOOK_AROUND);
		}
		Speech.say(level, v, Component.translatable("errand.jaymoskingdoms.resume." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		d.started = now;
		d.arrived = -1L;
		d.resumeAt = now + RESUME_PAUSE;
		d.travel = Courses.travel(v, d.to);
		DOING.put(v.getUUID(), d);
		Courses.fresh(v);
		ErrandWork.hold(v, inHand(d));
		v.getNavigation().stop();
		return true;
	}

	/** (b3) Where they're off to for {@code kind}, in their own words. */
	static Component where(Kind kind) {
		return Component.translatable("errand.jaymoskingdoms.where." + kind.key());
	}

	/** (b3, {@link Courses#line}) The errand {@code v} is about, or was stopped from a moment ago ({@link Kind#key}); null if none. */
	public static @Nullable String errand(Villager v) {
		Doing d = DOING.get(v.getUUID());
		if (d == null) {
			Cut c = CUT.get(v.getUUID());
			d = c == null ? null : c.doing();
		}
		return d == null ? null : d.kind.key();
	}

	/**
	 * (b1) {@code v} can be called away (to a meal, a neighbour's call): it's about nothing, or it has done the heart of what it's
	 * about (half its stay there).
	 */
	static boolean interruptible(Villager v) {
		Doing d = DOING.get(v.getUUID());
		return d == null || d.arrived >= 0 && v.level().getGameTime() - d.arrived >= d.linger / 2;
	}

	/** Free for a routine at {@code t}: awake, unafraid, not working, guarding, fighting or talking (nor at a festival or a service). */
	public static boolean free(Villager v, long t) {
		return !Festivals.going(v) && !Services.attending(v) && freeOf(v, t);
	}

	/** {@link #free}, a festival aside (Festivals asks this of its own). */
	static boolean freeOf(Villager v, long t) {
		// ((0.7.299) at a meal, or a visitor about their own day: Meals, Visitors)
		if (!idle(v) || Meals.eating(v) || Visitors.is(v)) {
			return false;
		}
		if (v instanceof Worker soldier && WarParties.isSoldier(soldier)) {
			// (a soldier on the march isn't off duty: one went from a siege to carry a letter)
			return false;
		}
		if (v instanceof Worker w && w.role() >= 0) {
			// (the realm's workers and guards have their own day; (0.7.175) its ruler and guards have hours off, and
			// spend them among their people)
			return Rulers.offDuty(v, w, t);
		}
		String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (job.equals("guard") || job.equals("archer")) {
			return false;
		}
		return offWork(v, t);
	}

	/** {@code v} has a trade to be at in working hours (and a workplace for it). */
	static boolean hasTrade(Villager v) {
		return !v.isBaby() && !v.getVillagerData().profession().is(VillagerProfession.NONE)
			&& !v.getVillagerData().profession().is(VillagerProfession.NITWIT) && !noWorkplace(v);
	}

	/** {@code t} is {@code v}'s own time, whatever they're doing with it: no trade, or its working hours are over. */
	private static boolean offWork(Villager v, long t) {
		return t < WORK_FROM || t >= WORK_TO || !hasTrade(v);
	}

	/** {@link SeatLife}: {@code v}, sitting, still has the time to: not on duty, nor due at their trade. */
	static boolean ownTime(Villager v, long t) {
		return v instanceof Worker w && w.role() >= 0 ? Rulers.offDuty(v, w, t) : offWork(v, t);
	}

	/**
	 * A trade whose job site is a block (a vanilla trade) but who has none just now, nor one they're on their way to,
	 * isn't at work in work hours, so they get their pastimes too. Our own trades have no job-site block, and their own
	 * day (a cook's kitchen, a worker's shift), so they're left to it.
	 */
	private static boolean noWorkplace(Villager v) {
		VillagerProfession job = v.getVillagerData().profession().value();
		// (Andy, 2026-12-03: "priests, court wizards/necromancers and healers should still be able to do their job anywhere")
		return job.acquirableJobSite() != net.minecraft.world.entity.ai.village.poi.PoiType.NONE && !Meals.cook(v) && !Homemaking.worksAnywhere(v)
			&& v.getBrain().checkMemory(MemoryModuleType.JOB_SITE, net.minecraft.world.entity.ai.memory.MemoryStatus.VALUE_ABSENT)
			&& !v.getBrain().checkMemory(MemoryModuleType.POTENTIAL_JOB_SITE, net.minecraft.world.entity.ai.memory.MemoryStatus.VALUE_PRESENT);
	}

	/**
	 * (0.7.299) Nothing else has {@code v} just now: awake, unafraid, not fighting, talking, carrying, rioting or playing
	 * ({@link Meals} asks this of a meal, which a trade breaks off for).
	 */
	public static boolean idle(Villager v) {
		return !(RunForHelp.running(v) || Gravediggers.busy(v) || Neighbours.meeting(v) || Overheard.inScene(v) || SceneMood.held(v) || Couriers.carrying(v) || Envoys.is(v) || Grudges.busy(v) || v.isSleeping() || v.isPassenger() || v.isNoAi() || Comrades.target(v) != null || v.hurtTime > 0 || Frights.afraid(v.getUUID())
			|| Theft.rioting(v) || Approaches.talking(v) || Quests.listening(v) || Tag.playing(v) || Trespass.watching(v) || McaCompat.busy(v)
			|| McaCompat.panicking(v) || Hermits.is(v) || Rickshaws.onDuty(v) || WarAlert.carrying(v) || Downed.helping(v)
			// (0.7.454) walking someone to where they asked, or pointing the way
			|| Directions.guiding(v)
			// (at a Hearthstead work spot or seat, or one of its village's moments)
			|| HearthWork.busy(v) || HearthDays.busy(v)
			// (sat indoors of an evening, or out of the rain: SpotLife)
			|| SpotLife.busy(v)
			// (sitting about the town, at the fire, cooking the shared pot or fitting out the square: SeatLife, SharedPot, SquareSeats)
			|| SeatLife.busy(v) || TownFiresides.sitting(v) || SharedPot.busy(v) || SquareSeats.busy(v)
			// (carrying water, a dew cloth, snowmelt: WaterChores)
			|| WaterChores.busy(v)
			// (a tanner going the round of their yard: TannerWork)
			|| TannerWork.busy(v)
			// (out of town on an outing, a walk, a hunt, a fishing trip: Outings)
			|| Outings.busy(v)
			// (fetching, washing up, carrying plates in an eatery at mealtime: KitchenHands)
			|| KitchenHands.busy(v)
			// (on a horse mill's bar, or leading the town's mill horse: MillHands, MillHorses)
			|| MillHands.busy(v) || MillHorses.leading(v)
			// (sitting down to talk, or the barkeep taking them drinks: SitDownTalks)
			|| SitDownTalks.busy(v)
			// (a farmstead lumberjack at a tree or the woodpile, a trapper at the snares: Lumberjacks, Trappers)
			|| Lumberjacks.busy(v) || Trappers.busy(v)
			// (a farmstead beekeeper's, prospector's or forager's round: SteadingRounds)
			|| SteadingRounds.busy(v)
			// (in the middle of something in the street: StreetFolk's holds, for StreetSense, WeatherLife, StreetScenes, FestivalGames)
			|| StreetFolk.held(v));
	}

	/** {@link NpcTasks}: the routine {@code v} is about just now ({@link Kind#key}), or null. */
	static @Nullable String doing(Villager v) {
		Doing d = DOING.get(v.getUUID());
		return d == null ? null : d.kind.key();
	}

	/** {@code v} takes up something fitting the hour. */
	private static void start(ServerLevel level, Faction f, Landmarks marks, Villager v, List<Villager> folk, long t, long now) {
		RandomSource random = level.getRandom();
		int linger = LINGER_MIN + random.nextInt(LINGER_MORE);
		// (a fire or a monster seen near, to one whose nature can't abide it: away from it first)
		Surroundings.Seen danger = Surroundings.danger(v);
		if (danger != null) {
			Doing away = shy(level, v, danger, now);
			begin(v, away, danger.kind() == Surroundings.Kind.FOE ? RUN : WALK);
			say(level, v, Kind.SHY, random);
			return;
		}
		// (a pressing need comes first: a bite outside mealtimes, or a drink; boredom is the pastimes below)
		Needs.Need need = Needs.pressing(v);
		if (need == Needs.Need.HUNGER && !v.isBaby() && Meals.snack(level, f, v)) {
			return;
		}
		if (need == Needs.Need.THIRST) {
			// (in snowy country, snow scooped and melted over a fire: WaterChores)
			if (!v.isBaby() && WaterChores.meltSnow(level, v, now)) {
				return;
			}
			Doing drink = drink(level, f, marks, v, now, Set.of());
			if (drink != null) {
				begin(v, drink, WALK);
				return;
			}
		}
		if (v.isBaby()) {
			kid(level, f, marks, v, folk, t, now, linger);
			return;
		}
		// ((n7) at dusk, before all else, the round of the house: the lamp, the children, the gate: HomeErrands)
		if (t >= HomeErrands.DUSK_FROM && !Rulers.is(v) && HomeErrands.roundDue(level, v)) {
			BlockPos step = household(level, v, Kind.SWEEP, random);
			Doing dusk = step == null ? null : at(level, v, Kind.DUSK, step, now, LINGER_MIN / 3);
			if (dusk != null) {
				begin(v, dusk, WALK);
				return;
			}
		}
		// (DayPlans: the day's own step when one is due; while one is, they wait its turn rather than take up anything else)
		boolean plans = DayPlans.keeps(v);
		Kind planned = plans ? DayPlans.due(level, f, v, folk, t, random) : null;
		if (planned == null && plans && DayPlans.hasDue(level, v, folk, t)) {
			return;
		}
		// ((w2) bell time, MCA's meeting hours: to the bell, once a day, for a word in twos and threes, the stalls or a seat:
		// BellTime; it was MCA's stroll round and round the bell)
		if (planned == null && !Rulers.is(v) && !Steadings.is(f) && BellTime.due(level, v, random)) {
			BlockPos bell = plans ? DayPlans.market(level, f, random) : f.seat();
			Doing b = new Doing(Kind.MARKET, Construction.standable(level, bell.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3), 3), now, linger);
			b.at = bell;
			b.bell = true;
			BellTime.going(level, v);
			begin(v, b, WALK);
			return;
		}
		// (most of the time, the best of what they've seen round them, scored by their nature and needs; their plan's step first)
		if (planned == null && !Rulers.is(v) && random.nextFloat() < SCAN_SHARE) {
			Doing seen = fromScan(level, v, t, now, linger);
			if (seen != null) {
				begin(v, seen, WALK);
				return;
			}
		}
		List<Kind> kinds = new ArrayList<>();
		if (t < WORK_FROM) {
			kinds.addAll(List.of(Kind.WATER, Kind.WATER, Kind.GARDEN, Kind.MARKET, Kind.SWEEP, Kind.CHORES, Kind.ANIMALS,
				Kind.FIREWOOD, Kind.WASH, Kind.MEND, Kind.QUERN));
		} else if (t < EVENING) {
			kinds.addAll(List.of(Kind.MARKET, Kind.MARKET, Kind.CHAT, Kind.CHAT, Kind.STROLL, Kind.GARDEN, Kind.WATER, Kind.CHORES, Kind.READ,
				Kind.SHOP, Kind.SHOP, Kind.ANIMALS, Kind.WATCH, Kind.GIFT, Kind.VISIT, Kind.MEND, Kind.WASH, Kind.FIREWOOD, Kind.QUERN));
			// ((0.7.299) lunch is a real meal now, cooked at home or bought in town: Meals)
		} else {
			kinds.addAll(List.of(Kind.FIRE, Kind.FIRE, Kind.HOME, Kind.CHAT, Kind.DANCE, Kind.CHORES, Kind.READ, Kind.SWEEP, Kind.FIREWOOD, Kind.VISIT));
		}
		if (Rulers.is(v)) {
			// (0.7.181) a ruler's own hours: they dine at midday, and at leisure take the garden, a stroll and the animals
			// (and a word with whoever is near), where townsfolk have their trades
			kinds.clear();
			if (t >= RoyalDress.MEAL_FROM && t < RoyalDress.MEAL_TO) {
				kinds.addAll(List.of(Kind.LUNCH, Kind.LUNCH, Kind.CHAT));
			} else if (t < EVENING) {
				kinds.addAll(List.of(Kind.GARDEN, Kind.STROLL, Kind.ANIMALS, Kind.CHAT, Kind.CHAT, Kind.READ));
			} else {
				kinds.addAll(List.of(Kind.FIRE, Kind.CHAT, Kind.DANCE, Kind.READ, Kind.HOME));
			}
		}
		if (plans && planned == null) {
			// (the day's plan done for this part of it: their time's their own, and what they see round them fills it)
			return;
		}
		Kind kind = planned != null ? planned : kinds.get(random.nextInt(kinds.size()));
		if (Steadings.is(f)) {
			// (a farmstead has no market, shop or temple: that time goes on the household's own work)
			kind = steadingKind(kind, marks, random);
		}
		Doing d = switch (kind) {
			case WATER -> {
				// ((e1) their own water fetched home, poured into the cauldron or the barrel outside: WaterChores; with no
				// home to take it to, the old dip at the well, the pond or the river)
				if (WaterChores.fetchHome(level, f, v, now)) {
					if (planned != null) {
						DayPlans.finished(v, planned, t);
					}
					yield null;
				}
				// (the well first, where the town has a clean one; else the pond or river)
				Works.Built well = Wells.nearest(level, f, v.blockPosition(), true);
				BlockPos w = well == null ? null : Wells.water(level, well);
				yield at(level, v, kind, w != null ? w : pick(marks.water(), v, random), now, linger);
			}
			case GARDEN -> at(level, v, kind, pick(marks.garden(), v, random), now, linger);
			case FIRE -> {
				BlockPos fire = pick(marks.fires(), v, random);
				yield fire != null ? at(level, v, kind, fire, now, linger) : at(level, v, Kind.MARKET, f.seat(), now, linger);
			}
			case MARKET -> {
				// ((r10) now and then the liege's market, where it's near: DayPlans)
				BlockPos bell = plans ? DayPlans.market(level, f, random) : f.seat();
				Doing m = at(level, v, kind, bell, now, linger);
				// (milling about the bell, not all on one spot)
				m.to = Construction.standable(level, bell.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 3);
				yield m;
			}
			case STROLL -> {
				// (out to open ground under the sky: a point that fell on a building aimed at its roof, Grounded)
				BlockPos to = null;
				for (int tries = 0; tries < STROLL_TRIES && to == null; tries++) {
					double angle = random.nextDouble() * Math.PI * 2;
					int r = STROLL_MIN + random.nextInt(STROLL_MORE);
					to = Grounded.skyGround(level, f.seat().offset((int)(Math.cos(angle) * r), 0, (int)(Math.sin(angle) * r)));
				}
				yield to != null ? new Doing(kind, to, now, LINGER_MIN / 3) : null;
			}
			case HOME -> {
				GlobalPos home = McaCompat.home(v).orElse(null);
				yield home != null && home.dimension() == level.dimension() ? new Doing(kind, home.pos(), now, linger) : null;
			}
			case CHAT -> {
				// (the friend the day's plan has them calling on, if about; else whoever's nearest)
				Villager planFriend = planned == Kind.CHAT ? DayPlans.friend(v, folk) : null;
				Villager friend = planFriend != null && planFriend.distanceToSqr(v) <= CALL_RANGE * CALL_RANGE * 4 ? planFriend : nearest(v, folk, false);
				// (0.7.19) nobody calls on someone they can't stand
				if (friend == null || DOING.containsKey(friend.getUUID()) || !free(friend, t) || Neighbours.regard(v, friend) <= Neighbours.DISLIKE) {
					yield null;
				}
				Doing c = new Doing(kind, friend.blockPosition(), now, linger);
				c.with = friend;
				yield c;
			}
			case CHORES, READ, SWEEP -> {
				BlockPos thing = household(level, v, kind, random);
				yield thing == null ? null : at(level, v, kind, thing, now, linger);
			}
			case LUNCH -> {
				// (at home if they've one, else out by the bell)
				GlobalPos home = McaCompat.home(v).orElse(null);
				BlockPos spot = home != null && home.dimension() == level.dimension() ? home.pos()
					: f.seat().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4);
				yield new Doing(kind, Construction.standable(level, spot, 3), now, linger);
			}
			case SHOP -> {
				Villager trader = trader(v, folk, random);
				yield trader == null ? null : following(kind, trader, now, linger);
			}
			case ANIMALS -> {
				List<net.minecraft.world.entity.animal.Animal> beasts = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
					new AABB(f.seat()).inflate(OTHERS_RANGE), a -> a.isAlive() && !a.isVehicle() && !(a instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h && h.isTamed()));
				yield beasts.isEmpty() ? null : following(kind, beasts.get(random.nextInt(beasts.size())), now, linger);
			}
			case WATCH -> {
				List<net.minecraft.server.level.ServerPlayer> strangers = level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
					new AABB(v.blockPosition()).inflate(CALL_RANGE), p -> !p.isSpectator() && !p.isInvisible() && stranger(f, v, p));
				yield strangers.isEmpty() ? null : following(kind, strangers.get(random.nextInt(strangers.size())), now, LINGER_MIN);
			}
			case DANCE -> {
				BlockPos fire = pick(marks.fires(), v, random);
				Doing dance = at(level, v, kind, fire != null ? fire : f.seat(), now, linger);
				dance.to = Construction.standable(level, dance.at.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2), 3);
				yield dance;
			}
			case PRAY -> {
				// ((r10) the realm's temple, by its altar)
				BlockPos altar = DayPlans.temple(level, v);
				yield altar == null ? null : at(level, v, kind, altar, now, linger);
			}
			case FIREWOOD -> {
				BlockPos bed = McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(GlobalPos::pos).orElse(v.blockPosition());
				// ((Andy's pick l2) a farmstead lumberjack's woodpile near: a log off it, paid for, rather than the woods: Lumberjacks)
				java.util.Map.Entry<java.util.UUID, BlockPos> pile = HomesteadTrades.of(v) == HomesteadTrades.LUMBERJACK ? null
					: Lumberjacks.pileNear(level, bed, PILE_REACH, v);
				BlockPos log = pile == null || NpcPockets.purse(level, v) < Lumberjacks.LOG_PRICE ? null : Lumberjacks.takeFrom(level, pile.getValue());
				if (log != null) {
					yield at(level, v, kind, log, now, LINGER_MIN / 3);
				}
				yield at(level, v, kind, HomeErrands.tree(level, bed), now, Math.min(linger, LINGER_MIN));
			}
			case WASH -> {
				Doing wash = at(level, v, kind, pick(marks.water(), v, random), now, Math.min(linger, LINGER_MIN));
				if (wash != null) {
					wash.colour = net.minecraft.world.item.DyeColor.values()[random.nextInt(net.minecraft.world.item.DyeColor.values().length)];
				}
				yield wash;
			}
			case GIFT -> {
				Villager friend = HomeErrands.friend(v, folk);
				BlockPos door = friend == null ? null : HomeErrands.door(level, friend);
				if (door == null) {
					yield null;
				}
				Doing gift = new Doing(kind, Courses.aim(level, v, door, 2), now, LINGER_MIN / 3);
				gift.recipient = friend;
				// ((f2) a bouquet or a potted flower from a forager, bought, half the time there's one put by)
				ItemStack flowers = random.nextBoolean() ? Foragers.giftFor(level, f, v) : ItemStack.EMPTY;
				gift.carried = flowers.isEmpty() ? HomeErrands.gift(level, f, random) : flowers;
				yield gift;
			}
			case VISIT -> {
				Villager ailing = HomeErrands.ailing(level, v, folk);
				if (ailing == null) {
					yield null;
				}
				Doing visit = following(kind, ailing, now, linger + LINGER_MIN);
				visit.carried = Storage.take(level, f, s -> s.is(net.minecraft.world.item.Items.BREAD) || Storage.isFood(s), 1);
				yield visit;
			}
			case MEND -> {
				HomeErrands.Mend m = HomeErrands.broken(level, f, v);
				Doing mend = m == null ? null : at(level, v, kind, m.at(), now, LINGER_MIN / 3);
				if (mend != null) {
					mend.mend = m;
				}
				yield mend;
			}
			case DUSK -> {
				BlockPos step = household(level, v, Kind.SWEEP, random);
				yield step == null ? null : at(level, v, kind, step, now, LINGER_MIN / 3);
			}
			case QUERN -> {
				// ((m3) the town's spare wheat ground at home: Querns; wheat left in the quern from last time is finished first)
				BlockPos quern = v.isBaby() ? null : Querns.home(level, v);
				if (quern == null) {
					yield null;
				}
				boolean leftover = !Querns.input(level, quern).isEmpty();
				ItemStack wheat = leftover ? ItemStack.EMPTY : Querns.wheat(level, f);
				if (!leftover && wheat.isEmpty()) {
					yield null;
				}
				Doing grind = at(level, v, kind, quern, now, LINGER_MIN * 2);
				if (grind == null) {
					Storage.put(level, f, wheat);
					yield null;
				}
				grind.carried = wheat;
				yield grind;
			}
			case PLAY, HIDE, STONES, TAGALONG, DRINK, FORAGE, SHUT, SHY, CARRY, HANG, HELP -> null;
		};
		if (d != null) {
			begin(v, d, WALK);
		} else if (planned != null && !WaterChores.busy(v)) {
			// (a step that can't be had today, no friend about, no temple near: struck off, on to the next)
			DayPlans.finished(v, planned, t);
		}
	}

	/**
	 * (Andy's pick w2) What a farmstead household does instead of the town's parts of a day ({@link Steadings}): the
	 * garden, the beasts or the house for the market and the shops, reading for the temple, home for a fire they haven't got.
	 */
	private static Kind steadingKind(Kind kind, Landmarks marks, RandomSource random) {
		return switch (kind) {
			case MARKET, SHOP -> new Kind[] {Kind.GARDEN, Kind.ANIMALS, Kind.CHORES, Kind.FIREWOOD}[random.nextInt(4)];
			case PRAY -> Kind.READ;
			case FIRE, DANCE -> marks.fires().isEmpty() ? Kind.HOME : kind;
			default -> kind;
		};
	}

	/** (WATCH) {@code p} is a stranger to {@code v}'s town; on a farmstead, to {@code v} (no warmth with them yet: MCA's hearts). */
	private static boolean stranger(Faction f, Villager v, net.minecraft.server.level.ServerPlayer p) {
		return Steadings.is(f) ? McaCompat.heartsOf(v, p) <= 0 : Reputation.get(p, f.id()) < STRANGER_REP;
	}

	/** A water errand: fetching it, a drink, skipping stones. */
	private static boolean water(Kind kind) {
		return kind == Kind.WATER || kind == Kind.DRINK || kind == Kind.STONES || kind == Kind.WASH;
	}

	/**
	 * (g2) {@code d}'s place couldn't be got to: the same thing somewhere else (another water, garden, fire, the next place to
	 * drink, something else of theirs at home), not near anywhere tried. Null if there's nowhere else.
	 */
	private static @Nullable Doing elsewhere(ServerLevel level, Faction f, Landmarks marks, Villager v, Doing d, long now) {
		Set<BlockPos> tried = d.tried != null ? d.tried : new HashSet<>();
		tried.add(d.to);
		if (d.at != null) {
			tried.add(d.at);
		}
		Doing next = switch (d.kind) {
			case WATER, STONES, WASH -> at(level, v, d.kind, untried(marks.water(), v, tried), now, d.linger);
			case GARDEN -> at(level, v, d.kind, untried(marks.garden(), v, tried), now, d.linger);
			case FIRE, DANCE -> at(level, v, d.kind, untried(marks.fires(), v, tried), now, d.linger);
			case DRINK -> drink(level, f, marks, v, now, tried);
			case CHORES, READ, SWEEP -> {
				BlockPos thing = household(level, v, d.kind, level.getRandom(), tried);
				yield thing == null ? null : at(level, v, d.kind, thing, now, d.linger);
			}
			default -> null;
		};
		if (next != null) {
			next.tried = tried;
		}
		return next;
	}

	/** The nearest of {@code spots} to {@code v} that isn't by a place already tried. */
	private static @Nullable BlockPos untried(List<BlockPos> spots, Villager v, Set<BlockPos> tried) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos s : spots) {
			if (near(s, tried)) {
				continue;
			}
			double d = s.distSqr(v.blockPosition());
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	/** {@code at} is within {@link #TRIED_NEAR} of a place already tried (the same pond, the same bed of flowers). */
	private static boolean near(BlockPos at, Set<BlockPos> tried) {
		for (BlockPos t : tried) {
			if (t.closerThan(at, TRIED_NEAR)) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable Doing at(ServerLevel level, Villager v, Kind kind, @Nullable BlockPos thing, long now, int linger) {
		if (thing == null) {
			return null;
		}
		// (a spot by it that a path really reaches: Courses)
		Doing d = new Doing(kind, Courses.aim(level, v, thing, 2), now, linger);
		d.at = thing;
		return d;
	}

	/** One think while at it; false once it's done (or can't be). */
	private static boolean step(ServerLevel level, Faction f, Landmarks marks, Villager v, Doing d, long now) {
		RandomSource random = level.getRandom();
		if (d.resumeAt > now) {
			// ((b2) "now, where was I...": stood a moment before going back to it)
			v.getNavigation().stop();
			return true;
		}
		if (d.bell && d.arrived >= 0) {
			// ((w2) at the bell: BellTime has them till they're done, then they're off with a purpose)
			BellTime.Step at = BellTime.step(level, f, v, now, got -> d.carried = got);
			if (at == BellTime.Step.GOING) {
				return true;
			}
			if (at == BellTime.Step.TALKING) {
				return false;
			}
			BellTime.left(v);
			Doing next = after(level, f, v, d, now);
			if (next == null) {
				soon(v);
				return false;
			}
			if (DayPlans.keeps(v)) {
				DayPlans.finished(v, d.kind, Royals.timeOfDay(level));
			}
			begin(v, next, WALK);
			return true;
		}
		if (d.kind == Kind.PLAY) {
			return play(level, v, d, now);
		}
		if (d.kind == Kind.HIDE) {
			return seek(level, v, d, now);
		}
		if (d.other != null) {
			if (!d.other.isAlive() || d.other.level() != level || d.other.distanceToSqr(v) > OTHERS_RANGE * OTHERS_RANGE || now - d.started > d.linger + TRAVEL_TICKS) {
				return false;
			}
			// (a stranger is eyed from a little way off; the rest close to)
			d.to = d.kind == Kind.WATCH ? BlockPos.containing(d.other.position().add(v.position().subtract(d.other.position()).normalize().scale(WATCH_FROM)))
				: d.other.blockPosition();
		}
		if (d.with != null) {
			if (!d.with.isAlive() || d.with.distanceToSqr(v) > CALL_RANGE * CALL_RANGE || d.arrived >= 0 && !DOING.containsKey(d.with.getUUID())) {
				return false;
			}
			d.to = d.with.blockPosition();
		}
		boolean following = d.with != null || d.other != null;
		// ((g1) there, or as near as a path gets and in sight of it: Courses)
		boolean there = d.arrived >= 0 && !following ? v.blockPosition().closerThan(d.to, ARRIVE + 1)
			: Courses.there(v, d.to, following ? null : d.at, following ? ARRIVE + 1 : ARRIVE);
		if (!there && d.other != null) {
			// (after them: an animal wanders, a tradesperson goes about their work, a stranger walks on)
			if (d.arrived < 0 && Courses.noWay(v, d.to, null, ARRIVE + 1)) {
				// ((g2) behind a fence or across water: a word on it, and let be)
				Courses.gaveUp(level, v, "person");
				return false;
			}
			walk(v, d.to, WALK);
			return true;
		}
		if (!there) {
			if (d.arrived >= 0 && d.with != null) {
				// (the other walked off: the chat's over)
				return false;
			}
			if (d.arrived < 0 && now - d.started > d.travel) {
				return false;
			}
			if (d.arrived < 0 && Courses.noWay(v, d.to, d.at, ARRIVE)) {
				// ((g2) no way to it: a scratch of the head and a word, then the next place for the same thing)
				Courses.gaveUp(level, v, water(d.kind) ? "water" : d.with != null ? "person" : "place");
				Doing next = elsewhere(level, f, marks, v, d, now);
				if (next == null) {
					return false;
				}
				begin(v, next, WALK);
				return true;
			}
			// ((g4) kept on course; (wandered once there: back to it)
			Courses.keep(v, d.to, WALK, 1);
			return true;
		}
		if (d.arrived < 0) {
			d.arrived = now;
			if (!following) {
				// (where they stand is where they're at it: as near as a path got, it may be short of the spot: Courses)
				d.to = v.blockPosition();
			}
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			if (d.with != null && !DOING.containsKey(d.with.getUUID())) {
				// (the one called on stops for the chat; a chat warms them a little to each other)
				Neighbours.shift(v, d.with, 1);
				Doing back = new Doing(Kind.CHAT, v.blockPosition(), now, d.linger);
				back.with = v;
				back.arrived = now;
				DOING.put(d.with.getUUID(), back);
				d.with.getNavigation().stop();
			}
			Component read = d.kind == Kind.CHAT ? ErrandWork.readLine(v) : null;
			if (read != null) {
				// ((e7) what they read lately comes up)
				Speech.say(level, v, read, Speech.WHITE, SPEECH_RANGE);
			} else if (d.kind != Kind.CARRY) {
				say(level, v, d.kind, random);
			}
			// ((e3, e5, e6) what the errand leaves behind: ErrandWork)
			switch (d.kind) {
				case MARKET -> {
					// (a farmstead has no stalls: nothing bought, nobody's coin lost: Steadings; (w2) at the bell, at the last stall)
					if (d.bell && d.at != null) {
						BellTime.arrived(level, f, v, d.at, now);
					} else if (!Steadings.is(f)) {
						d.carried = ErrandWork.buy(level, f, v, random);
					}
				}
				case ANIMALS -> {
					if (d.other != null) {
						ErrandWork.animals(level, f, v, d.other);
					}
				}
				case CHORES -> {
					if (d.at != null) {
						ErrandWork.housework(level, f, v, d.at, Royals.timeOfDay(level) >= EVENING);
					}
				}
				case CARRY -> {
					ErrandWork.stow(level, v, d.at, d.carried);
					d.carried = ItemStack.EMPTY;
				}
				// ((n1 to n7) HomeErrands)
				case HANG -> {
					if (d.at != null) {
						HomeErrands.hang(level, v, d.at, d.colour);
					}
					ErrandWork.letGo(v);
				}
				case GIFT -> {
					HomeErrands.deliver(level, v, d.recipient, d.carried);
					d.carried = ItemStack.EMPTY;
				}
				case VISIT -> {
					if (d.other instanceof Villager them) {
						HomeErrands.call(level, v, them, d.carried);
					}
					d.carried = ItemStack.EMPTY;
				}
				case MEND -> HomeErrands.mend(level, f, v, d.mend);
				case DUSK -> HomeErrands.round(level, f, v, d.at == null ? null : d.at.above());
				case QUERN -> {
					if (d.at != null) {
						Querns.load(level, f, v, d.at, d.carried);
					}
					d.carried = ItemStack.EMPTY;
					ErrandWork.letGo(v);
				}
				default -> {
				}
			}
			if (d.kind == Kind.DRINK) {
				sip(level, v, d);
			} else if (d.kind == Kind.FORAGE) {
				forage(level, v, d);
			} else if (d.kind == Kind.SHUT) {
				shut(level, v, d);
			}
		}
		if (now - d.arrived > d.linger) {
			Doing next = after(level, f, v, d, now);
			if (next == null) {
				return false;
			}
			if (DayPlans.keeps(v)) {
				DayPlans.finished(v, d.kind, Royals.timeOfDay(level));
			}
			begin(v, next, WALK);
			return true;
		}
		// keep there, and about it
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (d.with != null) {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(d.with, true));
		} else if (d.other != null) {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(d.other, true));
		} else if (d.at != null) {
			v.getLookControl().setLookAt(Vec3.atCenterOf(d.at));
		}
		if (d.kind == Kind.QUERN && d.at != null) {
			// ((m3) the handle turned steadily round)
			Querns.turn(level, v, d.at);
		}
		if (random.nextFloat() < ACT_CHANCE) {
			act(level, v, d, random);
			d.acts++;
			// ((e2, e4, e6) each go at it does something: ErrandWork)
			switch (d.kind) {
				case GARDEN -> {
					if (d.at != null && d.acts % 2 == 1) {
						ErrandWork.garden(level, f, v, d.at, random);
					}
				}
				case SWEEP -> ErrandWork.sweep(level, v);
				case CHORES -> ErrandWork.tidy(level, v);
				case FIREWOOD -> HomeErrands.chop(level, v, d.at);
				case WASH -> HomeErrands.scrub(level, v, d.at);
				case HELP -> {
					// ((n6) with a parent seeing to the animals: seed scattered for the hens)
					if (d.other instanceof Villager parent && kindOf(parent) == Kind.ANIMALS) {
						HomeErrands.scatter(level, v);
					}
				}
				case VISIT -> {
					// (sat with them: they stay put while they're visited)
					if (d.other instanceof Villager them && !busy(them)) {
						them.getNavigation().stop();
					}
				}
				default -> {
				}
			}
		}
		if (random.nextFloat() < SAY_CHANCE) {
			say(level, v, d.kind, random);
		}
		return true;
	}

	/**
	 * ({@link ErrandWork}) {@code d} is done: what follows from it. From the market, what they bought carried home (e3); from
	 * housework, an empty cauldron filled (e6); from reading, what they read kept in mind (e7). The errand that follows, or null.
	 */
	private static @Nullable Doing after(ServerLevel level, Faction f, Villager v, Doing d, long now) {
		switch (d.kind) {
			case MARKET -> {
				if (d.carried.isEmpty()) {
					return null;
				}
				BlockPos chest = ErrandWork.homeChest(level, v);
				GlobalPos home = McaCompat.home(v).orElse(null);
				BlockPos to = chest != null ? chest : home != null && home.dimension() == level.dimension() ? home.pos() : null;
				if (to == null) {
					return null;
				}
				Doing carry = new Doing(Kind.CARRY, Courses.aim(level, v, to, 2), now, 20);
				carry.at = chest;
				carry.carried = d.carried;
				d.carried = ItemStack.EMPTY;
				return carry;
			}
			case CHORES -> {
				if (ErrandWork.dry(level, v)) {
					WaterChores.fetchHome(level, f, v, now);
				}
			}
			case READ -> ErrandWork.read(level, v, d.at, level.getRandom());
			case FIREWOOD -> {
				// ((n1) home with it, stacked in the stove's fuel; no stove, in the chest)
				ItemStack wood = Lumberjacks.isPile(level, d.at) ? Lumberjacks.buy(level, v, d.at) : ItemStack.EMPTY;
				if (wood.isEmpty()) {
					wood = HomeErrands.firewood(level, f, level.getRandom());
				}
				BlockPos stove = HomeErrands.stove(level, v);
				BlockPos to = stove != null ? stove : ErrandWork.homeChest(level, v);
				if (to == null) {
					pocket(level, v, carrying(d, wood));
					return null;
				}
				Doing carry = new Doing(Kind.CARRY, Courses.aim(level, v, to, 2), now, 20);
				carry.at = to;
				carry.carried = wood;
				return carry;
			}
			case QUERN -> {
				// ((m3) the flour put by: in the chest by the bed, else the storehouse)
				ItemStack flour = d.at == null ? ItemStack.EMPTY : Querns.takeFlour(level, d.at);
				if (flour.isEmpty()) {
					return null;
				}
				BlockPos chest = ErrandWork.homeChest(level, v);
				if (chest == null) {
					ItemStack left = Storage.put(level, f, flour);
					if (!left.isEmpty()) {
						v.spawnAtLocation(level, left);
					}
					return null;
				}
				Doing carry = new Doing(Kind.CARRY, Courses.aim(level, v, chest, 2), now, 20);
				carry.at = chest;
				carry.carried = flour;
				return carry;
			}
			case WASH -> {
				// ((n2) washed: hung on a fence by the house to dry)
				HomeErrands.rise(v);
				BlockPos fence = HomeErrands.line(level, v);
				if (fence == null) {
					return null;
				}
				Doing hang = new Doing(Kind.HANG, Courses.aim(level, v, fence, 2), now, 40);
				hang.at = fence;
				hang.colour = d.colour;
				return hang;
			}
			default -> {
			}
		}
		return null;
	}

	/** Doing the thing: a dip of the bucket, a hand in the soil, warming hands, a nod in the chat. */
	private static void act(ServerLevel level, Villager v, Doing d, RandomSource random) {
		switch (d.kind) {
			case WATER -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (d.at != null) {
					level.sendParticles(ParticleTypes.SPLASH, d.at.getX() + 0.5, d.at.getY() + 1.0, d.at.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.0);
					if (random.nextInt(4) == 0) {
						level.playSound(null, d.at, SoundEvents.BUCKET_FILL, SoundSource.NEUTRAL, 0.4F, 1.0F);
					}
				}
			}
			case GARDEN -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (d.at != null && random.nextInt(3) == 0) {
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, d.at.getX() + 0.5, d.at.getY() + 0.8, d.at.getZ() + 0.5, 3, 0.3, 0.2, 0.3, 0.0);
				}
			}
			case CHAT, MARKET -> {
				if (random.nextInt(3) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.5F, v.isBaby() ? 1.5F : 1.0F);
				}
			}
			case FIRE -> {
				if (d.at != null && random.nextInt(3) == 0) {
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
				}
			}
			case CHORES -> {
				v.swing(random.nextBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
				if (d.at != null && random.nextInt(4) == 0) {
					level.playSound(null, d.at, chore(level.getBlockState(d.at)), SoundSource.BLOCKS, 0.4F, 1.0F);
				}
			}
			case READ -> {
				if (random.nextInt(3) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.6F, 1.0F);
				}
				if (d.at != null && random.nextInt(4) == 0) {
					level.sendParticles(ParticleTypes.ENCHANT, d.at.getX() + 0.5, d.at.getY() + 1.2, d.at.getZ() + 0.5, 4, 0.2, 0.2, 0.2, 0.2);
				}
			}
			case PRAY -> {
				// (head bowed at the altar)
				if (random.nextInt(3) == 0) {
					Chats.emote(level, v, Chats.Emote.NOD);
				}
			}
			case SWEEP -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.WHITE_ASH, v.getX(), v.getY() + 0.1, v.getZ(), 8, 0.6, 0.05, 0.6, 0.02);
				if (random.nextInt(3) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.5F, 1.0F);
				}
			}
			case LUNCH -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				net.minecraft.world.item.Item food = random.nextInt(3) == 0 ? net.minecraft.world.item.Items.APPLE : net.minecraft.world.item.Items.BREAD;
				level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, food), v.getX(), v.getEyeY() - 0.2, v.getZ(),
					5, 0.1, 0.1, 0.1, 0.05);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
			}
			case SHOP -> {
				if (random.nextInt(3) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), random.nextBoolean() ? SoundEvents.VILLAGER_TRADE : SoundEvents.VILLAGER_AMBIENT,
						SoundSource.NEUTRAL, 0.5F, 1.0F);
				}
			}
			case ANIMALS -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (d.other != null && random.nextInt(3) == 0) {
					level.sendParticles(ParticleTypes.HEART, d.other.getX(), d.other.getEyeY() + 0.3, d.other.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
				}
			}
			case DANCE -> {
				v.getJumpControl().jump();
				v.setYRot(v.getYRot() + 45.0F + random.nextInt(90));
				v.setYHeadRot(v.getYRot());
				if (random.nextInt(2) == 0) {
					level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2.2, v.getZ(), 1, 0.3, 0.0, 0.3, random.nextInt(24) / 24.0);
				}
				if (random.nextInt(4) == 0) {
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.5F, 1.0F);
				}
			}
			case STONES -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (d.at != null) {
					// (it skips: two or three splashes out across the water)
					Vec3 dir = Vec3.atCenterOf(d.at).subtract(v.position()).multiply(1, 0, 1);
					dir = dir.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : dir.normalize();
					for (int i = 1; i <= 2 + random.nextInt(2); i++) {
						Vec3 s = Vec3.atCenterOf(d.at).add(dir.scale(i * 2.0));
						level.sendParticles(ParticleTypes.SPLASH, s.x, d.at.getY() + 1.0, s.z, 6, 0.15, 0.05, 0.15, 0.0);
					}
					level.playSound(null, d.at, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.4F, 1.4F);
				}
			}
			default -> {
			}
		}
	}

	/** Children playing chase: the runner darts about, the chaser after them; a tag swaps them. */
	private static boolean play(ServerLevel level, Villager v, Doing d, long now) {
		Villager other = d.with;
		if (other == null || !other.isAlive() || !DOING.containsKey(other.getUUID()) || now - d.started > d.linger
			|| other.distanceToSqr(v) > CALL_RANGE * CALL_RANGE) {
			return false;
		}
		if (!d.chaser) {
			if (v.distanceToSqr(other) < 25.0 || v.getNavigation().isDone()) {
				dart(v, other);
			}
			return true;
		}
		if (v.distanceTo(other) <= CHASE_REACH) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.6F, 1.7F);
			d.chaser = false;
			Doing theirs = DOING.get(other.getUUID());
			theirs.chaser = true;
			dart(v, other);
			if (level.getRandom().nextFloat() < 0.3F) {
				say(level, v, Kind.PLAY, level.getRandom());
			}
		} else {
			BehaviorUtils.setWalkAndLookTargetMemories(v, other, RUN, 0);
		}
		return true;
	}

	/** {@code v} darts off away from {@code from}, a little to one side. */
	private static void dart(Villager v, Villager from) {
		Vec3 away = v.position().subtract(from.position());
		if (away.lengthSqr() < 0.01) {
			away = new Vec3(1, 0, 0);
		}
		double side = (v.getRandom().nextDouble() - 0.5) * 1.5;
		Vec3 dir = away.normalize();
		Vec3 to = v.position().add(dir.x * DART - dir.z * side * DART, 0, dir.z * DART + dir.x * side * DART);
		walk(v, BlockPos.containing(to), RUN);
	}

	private static void walk(Villager v, BlockPos to, float speed) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, speed, 1);
	}

	private static void say(ServerLevel level, Villager v, Kind kind, RandomSource random) {
		Speech.say(level, v, Component.translatable("routine.jaymoskingdoms." + kind.key() + "." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}

	/**
	 * ({@link Needs}) Somewhere to drink: a water cauldron by their bed, their rain barrel, the town's well (unless it's been
	 * fouled), the tavern, in the jungle a vine or bamboo cut ({@link WaterChores#plant}), else open water that isn't foul
	 * (Andy's pick w2: they know better). Null if none; but one parched past caring ({@link Needs#GRUMBLE}) drinks from foul
	 * water all the same ({@link Doing#desperate}: "sometimes we get desperate").
	 */
	private static @Nullable Doing drink(ServerLevel level, Faction f, Landmarks marks, Villager v, long now, Set<BlockPos> tried) {
		int linger = LINGER_MIN / 3;
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home != null && home.dimension() == level.dimension()) {
			for (BlockPos p : BlockPos.betweenClosed(home.pos().offset(-CHORE_REACH, -2, -CHORE_REACH), home.pos().offset(CHORE_REACH, 2, CHORE_REACH))) {
				if (level.getBlockState(p).is(Blocks.WATER_CAULDRON) && !tried.contains(p)) {
					return at(level, v, Kind.DRINK, p.immutable(), now, linger);
				}
			}
		}
		BlockPos barrel = WaterAsks.barrel(level, v);
		if (barrel != null && !tried.contains(barrel)) {
			return at(level, v, Kind.DRINK, barrel, now, linger);
		}
		Works.Built well = Wells.nearest(level, f, v.blockPosition(), true);
		BlockPos wellWater = well == null ? null : Wells.water(level, well);
		if (wellWater != null && !near(wellWater, tried)) {
			return at(level, v, Kind.DRINK, wellWater, now, linger);
		}
		BlockPos tavern = Meals.tavern(level, f);
		if (tavern != null && !near(tavern, tried)) {
			// (a drink bought at the bar: no water block to it)
			return new Doing(Kind.DRINK, Courses.aim(level, v, tavern, 3), now, linger);
		}
		BlockPos plant = WaterChores.plant(level, v);
		if (plant != null && !tried.contains(plant)) {
			return at(level, v, Kind.DRINK, plant, now, linger);
		}
		List<BlockPos> fit = marks.water().stream().filter(w -> {
			float chance = FoulWater.chanceAt(level, w);
			return chance < FoulWater.FOUL && !near(w, tried);
		}).toList();
		if (!fit.isEmpty()) {
			return at(level, v, Kind.DRINK, pick(fit, v, level.getRandom()), now, linger);
		}
		if (Needs.get(v, Needs.Need.THIRST) < Needs.GRUMBLE) {
			return null;
		}
		Doing desperate = at(level, v, Kind.DRINK, untried(marks.water(), v, tried), now, linger);
		if (desperate != null) {
			desperate.desperate = true;
		}
		return desperate;
	}

	/**
	 * A drink, once there: a cauldron goes down a level (rain or a bucket fills it again), a rain barrel now and then; a vine
	 * or bamboo is cut and drunk from; one found dry gives nothing. Foul water drunk in desperation is drunk with a grimace
	 * and a cough.
	 */
	private static void sip(ServerLevel level, Villager v, Doing d) {
		if (d.at != null) {
			BlockState state = level.getBlockState(d.at);
			if (state.is(Blocks.WATER_CAULDRON)) {
				net.minecraft.world.level.block.LayeredCauldronBlock.lowerFillLevel(state, level, d.at);
			} else if (WaterAsks.isBarrel(state)) {
				if (WaterAsks.fill(state) <= 0) {
					return;
				}
				if (level.getRandom().nextInt(3) == 0) {
					WaterAsks.lower(level, d.at);
				}
			} else if (WaterChores.juicy(state)) {
				level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state), d.at.getX() + 0.5, d.at.getY() + 0.5,
					d.at.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.0);
				level.playSound(null, d.at, SoundEvents.GRASS_BREAK, SoundSource.NEUTRAL, 0.6F, 1.2F);
			} else if (!level.getFluidState(d.at).is(net.minecraft.tags.FluidTags.WATER)) {
				return;
			}
		}
		if (d.desperate) {
			Speech.say(level, v, Component.translatable("water.jaymoskingdoms.desperate." + level.getRandom().nextInt(WaterChores.LINES)), Speech.WHITE,
				SPEECH_RANGE);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.4F, 0.7F);
		}
		// (from their waterskin, filled here, held where it's seen)
		PackWater.atWater(level, v, !d.desperate);
		Needs.drank(v);
	}

	// ---- what they've seen round them (Surroundings) --------------------------------------------------------------------

	/**
	 * The first of the best things {@code v} has seen round it ({@link Surroundings#top}) it can take up: a bite, a drink, a
	 * chat with whoever it saw, an animal, a stranger to eye, chores at a chest, barrel or job block by its home, reading at a
	 * lectern, its bed of an evening, a door left open at dusk. Null if none of them will do.
	 */
	private static @Nullable Doing fromScan(ServerLevel level, Villager v, long t, long now, int linger) {
		for (Surroundings.Seen seen : Surroundings.top(v)) {
			if (seen.score() < Surroundings.WORTH) {
				break;
			}
			Entity e = seen.entity();
			Doing d = switch (seen.kind()) {
				case FOOD -> e != null ? following(Kind.FORAGE, e, now, FORAGE_LINGER) : at(level, v, Kind.FORAGE, seen.pos(), now, FORAGE_LINGER);
				case WATER -> at(level, v, Kind.DRINK, seen.pos(), now, LINGER_MIN / 3);
				case PERSON -> {
					if (!(e instanceof Villager friend) || DOING.containsKey(friend.getUUID()) || !free(friend, t)
						|| Neighbours.regard(v, friend) <= Neighbours.DISLIKE) {
						yield null;
					}
					Doing c = new Doing(Kind.CHAT, friend.blockPosition(), now, linger);
					c.with = friend;
					yield c;
				}
				case ANIMAL -> e != null && !e.isVehicle() ? following(Kind.ANIMALS, e, now, linger) : null;
				case STRANGER -> e != null ? following(Kind.WATCH, e, now, LINGER_MIN) : null;
				case CONTAINER -> at(level, v, Kind.CHORES, seen.pos(), now, linger);
				case WORKSTATION -> level.getBlockState(seen.pos()).is(Blocks.LECTERN) ? at(level, v, Kind.READ, seen.pos(), now, linger)
					: McaCompat.home(v).filter(h -> h.dimension() == level.dimension() && h.pos().closerThan(seen.pos(), CHORE_REACH + 2)).isPresent()
						? at(level, v, Kind.CHORES, seen.pos(), now, linger) : null;
				case BED -> t >= EVENING ? new Doing(Kind.HOME, seen.pos(), now, linger) : null;
				case DOOR -> {
					Doing shut = new Doing(Kind.SHUT, Construction.standable(level, seen.pos(), 2), now, LINGER_MIN / 10);
					shut.at = seen.pos();
					yield shut;
				}
				case HAZARD, FOE -> null;
			};
			if (d != null) {
				return d;
			}
		}
		return null;
	}

	/** Somewhere {@link #SHY_FAR} blocks off on the far side of {@code from}, to keep away from it a while. */
	private static Doing shy(ServerLevel level, Villager v, Surroundings.Seen from, long now) {
		Vec3 away = v.position().subtract(Vec3.atBottomCenterOf(from.pos())).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 0.01) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			away = new Vec3(Math.cos(a), 0.0, Math.sin(a));
		}
		BlockPos to = BlockPos.containing(v.position().add(away.normalize().scale(SHY_FAR)));
		return new Doing(Kind.SHY, Construction.standable(level, to, 3), now, SHY_LINGER);
	}

	/** A bite of what they found: food lying about (one of the stack), berries off a bush or a vine, a slice of cake. */
	private static void forage(ServerLevel level, Villager v, Doing d) {
		net.minecraft.world.item.Item food = null;
		if (d.other instanceof net.minecraft.world.entity.item.ItemEntity item) {
			net.minecraft.world.item.ItemStack stack = item.getItem();
			if (item.isAlive() && stack.has(net.minecraft.core.component.DataComponents.FOOD)) {
				food = stack.getItem();
				stack.shrink(1);
				if (stack.isEmpty()) {
					item.discard();
				} else {
					item.setItem(stack);
				}
			}
		} else if (d.at != null) {
			BlockState s = level.getBlockState(d.at);
			if (s.getBlock() instanceof net.minecraft.world.level.block.SweetBerryBushBlock && s.getValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE) >= 2) {
				level.setBlock(d.at, s.setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 1), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
				level.playSound(null, d.at, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 1.0F);
				food = net.minecraft.world.item.Items.SWEET_BERRIES;
			} else if (net.minecraft.world.level.block.CaveVines.hasGlowBerries(s)) {
				level.setBlock(d.at, s.setValue(net.minecraft.world.level.block.CaveVines.BERRIES, false), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
				level.playSound(null, d.at, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 1.0F);
				food = net.minecraft.world.item.Items.GLOW_BERRIES;
			} else if (s.getBlock() instanceof net.minecraft.world.level.block.CakeBlock) {
				int bites = s.getValue(net.minecraft.world.level.block.CakeBlock.BITES);
				if (bites < net.minecraft.world.level.block.CakeBlock.MAX_BITES) {
					level.setBlock(d.at, s.setValue(net.minecraft.world.level.block.CakeBlock.BITES, bites + 1), net.minecraft.world.level.block.Block.UPDATE_ALL);
				} else {
					level.removeBlock(d.at, false);
				}
				food = net.minecraft.world.item.Items.CAKE;
			}
		}
		if (food == null) {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, food), v.getX(), v.getEyeY() - 0.2, v.getZ(),
			5, 0.1, 0.1, 0.1, 0.05);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
		Needs.ate(v, FORAGE_FILL);
	}

	/** The door (or gate) they saw left open at dusk, shut. */
	private static void shut(ServerLevel level, Villager v, Doing d) {
		if (d.at == null) {
			return;
		}
		BlockState s = level.getBlockState(d.at);
		if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door && door.isOpen(s)) {
			door.setOpen(v, level, s, d.at, false);
		} else if (s.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock && s.getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN)) {
			level.setBlock(d.at, s.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, false), net.minecraft.world.level.block.Block.UPDATE_ALL);
			level.playSound(null, d.at, SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1.0F, 1.0F);
		} else {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		v.getLookControl().setLookAt(Vec3.atCenterOf(d.at));
	}

	// ---- (0.6.9) more to do ------------------------------------------------------------------------------------------

	/** What a child gets up to: chase or hide and seek with another, skipping stones, or tagging along after a grown-up. */
	private static void kid(ServerLevel level, Faction f, Landmarks marks, Villager v, List<Villager> folk, long t, long now, int linger) {
		RandomSource random = level.getRandom();
		int roll = random.nextInt(10);
		Villager friend = nearest(v, folk, true);
		boolean pair = friend != null && !DOING.containsKey(friend.getUUID()) && free(friend, t);
		if (roll < 6 && pair) {
			Kind kind = roll < 3 ? Kind.PLAY : Kind.HIDE;
			Doing a = new Doing(kind, v.blockPosition(), now, linger), b = new Doing(kind, friend.blockPosition(), now, linger);
			a.with = friend;
			b.with = v;
			b.chaser = true;
			a.arrived = b.arrived = now;
			DOING.put(v.getUUID(), a);
			DOING.put(friend.getUUID(), b);
			if (kind == Kind.PLAY) {
				dart(v, friend);
			} else {
				hide(v);
				say(level, friend, Kind.HIDE, random);
			}
			return;
		}
		// ((n6) helping: after a parent on an errand with the basket; else now and then a half bucket of water fetched home)
		Villager parent = HomeErrands.busyParent(v, folk);
		if (parent != null && random.nextBoolean()) {
			// ((s4) helping, a child walks)
			begin(v, following(Kind.HELP, parent, now, linger), WALK);
			say(level, v, Kind.HELP, random);
			return;
		}
		if (roll == 9 && t < EVENING && WaterChores.fetchHome(level, f, v, now, true)) {
			return;
		}
		Doing d = null;
		if (roll < 8) {
			d = at(level, v, Kind.STONES, pick(marks.water(), v, random), now, linger);
		}
		if (d == null) {
			Villager grown = nearest(v, folk, false);
			d = grown == null ? null : following(Kind.TAGALONG, grown, now, linger);
		}
		if (d != null) {
			// ((s4) skipping stones or tagging along, a child walks; it runs only at play: tag, hide and seek)
			begin(v, d, WALK);
		}
	}

	private static Doing following(Kind kind, Entity other, long now, int linger) {
		Doing d = new Doing(kind, other.blockPosition(), now, linger);
		d.other = other;
		return d;
	}

	/** Hide and seek: the hider runs off somewhere; the seeker counts, then looks; found, they swap. */
	private static boolean seek(ServerLevel level, Villager v, Doing d, long now) {
		Villager other = d.with;
		if (other == null || !other.isAlive() || !DOING.containsKey(other.getUUID()) || now - d.started > d.linger * 2L
			|| other.distanceToSqr(v) > CALL_RANGE * CALL_RANGE) {
			return false;
		}
		if (!d.chaser) {
			// (hiding: keep still once there)
			if (v.getNavigation().isDone()) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
			return true;
		}
		if (now - d.arrived < SEEK_COUNT) {
			// (counting, eyes shut)
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			return true;
		}
		if (v.distanceTo(other) <= FOUND) {
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.6F, 1.6F);
			say(level, v, Kind.HIDE, level.getRandom());
			// (found: now the other one counts)
			d.chaser = false;
			Doing theirs = DOING.get(other.getUUID());
			theirs.chaser = true;
			theirs.arrived = now;
			hide(v);
			return true;
		}
		BehaviorUtils.setWalkAndLookTargetMemories(v, other, WALK, 1);
		return true;
	}

	private static void hide(Villager v) {
		Vec3 to = net.minecraft.world.entity.ai.util.LandRandomPos.getPos(v, HIDE_FAR, 4);
		if (to != null) {
			walk(v, BlockPos.containing(to), RUN);
		}
	}

	/** Something about {@code v}'s home for {@code kind}: housework, a lectern, the door; null if there's nothing (or no home). */
	private static @Nullable BlockPos household(ServerLevel level, Villager v, Kind kind, RandomSource random) {
		return household(level, v, kind, random, Set.of());
	}

	/** {@link #household}, passing over things already tried ({@link #elsewhere}). */
	private static @Nullable BlockPos household(ServerLevel level, Villager v, Kind kind, RandomSource random, Set<BlockPos> tried) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return null;
		}
		List<BlockPos> found = new ArrayList<>();
		boolean dusk = Royals.timeOfDay(level) >= EVENING;
		for (BlockPos p : BlockPos.betweenClosed(home.pos().offset(-CHORE_REACH, -2, -CHORE_REACH), home.pos().offset(CHORE_REACH, 2, CHORE_REACH))) {
			BlockState state = level.getBlockState(p);
			boolean fits = switch (kind) {
				case READ -> state.is(Blocks.LECTERN) || state.is(Blocks.BOOKSHELF) || state.is(Blocks.CHISELED_BOOKSHELF);
				case SWEEP -> state.is(BlockTags.DOORS) && state.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
					== net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
				default -> ErrandWork.wantsDoing(state, dusk) || state.is(Blocks.BARREL) || state.is(Blocks.CHEST) || state.is(Blocks.FURNACE) || state.is(Blocks.SMOKER)
					|| state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON) || state.is(Blocks.LOOM)
					|| state.is(Blocks.CARTOGRAPHY_TABLE) || state.is(Blocks.FLETCHING_TABLE);
			};
			if (fits && !tried.contains(p) && !tried.contains(p.below())) {
				found.add(p.immutable());
			}
		}
		if (found.isEmpty()) {
			return null;
		}
		BlockPos thing = found.get(random.nextInt(found.size()));
		// (sweeping is done on the doorstep, not on the door; the at() spot stands above it, which for a door is beside it)
		return kind == Kind.SWEEP ? thing.below() : thing;
	}

	/** The sound of housework at {@code state}. */
	private static net.minecraft.sounds.SoundEvent chore(BlockState state) {
		if (state.is(Blocks.BARREL)) {
			return SoundEvents.BARREL_OPEN;
		}
		if (state.is(Blocks.CHEST)) {
			return SoundEvents.CHEST_OPEN;
		}
		if (state.is(Blocks.FURNACE) || state.is(Blocks.SMOKER)) {
			return SoundEvents.FURNACE_FIRE_CRACKLE;
		}
		if (state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON)) {
			return SoundEvents.BUCKET_EMPTY;
		}
		if (state.is(Blocks.LOOM)) {
			return SoundEvents.UI_LOOM_TAKE_RESULT;
		}
		return SoundEvents.WOOD_HIT;
	}

	/** Someone at their trade about now (not {@code v}), within reach, to call on; null if none. */
	private static @Nullable Villager trader(Villager v, List<Villager> folk, RandomSource random) {
		List<Villager> traders = new ArrayList<>();
		for (Villager o : folk) {
			if (o != v && !o.isBaby() && !o.getVillagerData().profession().is(VillagerProfession.NONE)
				&& !o.getVillagerData().profession().is(VillagerProfession.NITWIT) && !(o instanceof Worker w && w.role() >= 0)
				&& o.distanceToSqr(v) < CALL_RANGE * CALL_RANGE) {
				traders.add(o);
			}
		}
		return traders.isEmpty() ? null : traders.get(random.nextInt(traders.size()));
	}

	/** The nearest other villager to {@code v}, a child (or a grown one), within reach. */
	private static @Nullable Villager nearest(Villager v, List<Villager> folk, boolean child) {
		Villager best = null;
		double bestD = CALL_RANGE * CALL_RANGE;
		for (Villager o : folk) {
			if (o != v && o.isBaby() == child) {
				double d = o.distanceToSqr(v);
				if (d < bestD) {
					bestD = d;
					best = o;
				}
			}
		}
		return best;
	}

	/** One of {@code spots}, nearer ones likelier (the nearest of two picked at random). */
	private static @Nullable BlockPos pick(List<BlockPos> spots, Villager v, RandomSource random) {
		if (spots.isEmpty()) {
			return null;
		}
		BlockPos a = spots.get(random.nextInt(spots.size())), b = spots.get(random.nextInt(spots.size()));
		return a.distSqr(v.blockPosition()) <= b.distSqr(v.blockPosition()) ? a : b;
	}

	/** Water, garden and fires on the surface about {@code seat}. */
	private static Landmarks landmarks(ServerLevel level, BlockPos seat, long now) {
		List<BlockPos> water = new ArrayList<>(), garden = new ArrayList<>(), fires = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -LANDMARK_RANGE; dx <= LANDMARK_RANGE; dx += 2) {
			for (int dz = -LANDMARK_RANGE; dz <= LANDMARK_RANGE; dz += 2) {
				int x = seat.getX() + dx, z = seat.getZ() + dz;
				if (!com.jaymoskingdoms.Loaded.made(level, p.set(x, seat.getY(), z))) {
					continue;
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockState top = level.getBlockState(p.set(x, y - 1, z));
				BlockState over = level.getBlockState(p.set(x, y, z));
				if (top.is(Blocks.WATER) && water.size() < 64) {
					water.add(new BlockPos(x, y - 1, z));
				} else if (top.getBlock() instanceof CampfireBlock && Grounded.groundFire(level, new BlockPos(x, y - 1, z))) {
					// (a chimney's fire on a roof isn't the town's: Grounded)
					fires.add(new BlockPos(x, y - 1, z));
				} else if ((top.is(Blocks.COMPOSTER) || top.is(Blocks.FLOWER_POT) || top.is(BlockTags.FLOWER_POTS)) && garden.size() < 64) {
					garden.add(new BlockPos(x, y - 1, z));
				} else if ((over.is(BlockTags.FLOWERS) || over.getBlock() instanceof net.minecraft.world.level.block.CropBlock) && garden.size() < 64) {
					garden.add(new BlockPos(x, y, z));
				}
			}
		}
		return new Landmarks(water, garden, fires, now);
	}
}
