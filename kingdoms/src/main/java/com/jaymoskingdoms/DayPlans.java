package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.player.faith.Temples;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.pathfinder.Node;
import org.jspecify.annotations.Nullable;

/**
 * A day, not a dice roll. Andy (2026-12-08): "they should have a fairly routine travel path throughout their home or
 * kingdom that can change contextually". His picks (r1 to r3, r10 to r12):
 * <ul>
 * <li><b>The plan</b> (r1): each grown townsperson's day is laid out at dawn from their trade, temper and family: a habit
 * at dawn, three things in the morning and three in the afternoon for those not at a trade, two in the evening, with lunch and
 * supper ({@link Meals}), work (their trade's hours) and bed (MCA's) between. The habits come from who they are, so the day
 * keeps much the same shape; one or two things change from one day to the next ({@link #CHANGE}).</li>
 * <li><b>Bent by the day</b> (r3, {@link #bend}): rain or snow sends them indoors (and they run between doors,
 * {@code NpcStamina}), a market day or a larder running low sends them to the market, a kinsman lying hurt keeps them at
 * home, visitors in town draw them out to look, their mood leans them home or to the fire. Fires, monsters and war still
 * break any day ({@link Routines#free}).</li>
 * <li><b>Across the realm</b> (r10): a fiefdom's folk now and then take the market at their liege's seat when it's near
 * ({@link #LIEGE_MARKET}), and the devout go to pray at the realm's temple ({@link Routines.Kind#PRAY}). Guards already change
 * shifts at set hours ({@link Rulers#offDuty}).</li>
 * <li><b>Telling it</b> (r11): asked what they're doing (a hail), they say what's next today ({@link #line}); Jade's line shows the
 * step they're on (the routine's own).</li>
 * <li><b>Picked up again</b> (r12): a step cut short (a talk, a hail, a fright) isn't struck off; after a moment's thought
 * ({@link Pondering}) they go back to it.</li>
 * </ul>
 * Rulers keep their own leisure ({@link Routines}), and children their games.
 */
public final class DayPlans {
	/** The day's parts (time of day, ticks) and how many things each holds. */
	enum Part {
		DAWN(0L, Routines.WORK_FROM, 1), MORNING(Routines.WORK_FROM, Routines.LUNCH_FROM, 3), AFTERNOON(Routines.LUNCH_TO, Routines.EVENING, 3),
		EVENING(Routines.EVENING, Routines.NIGHT, 2);

		final long from, to;
		final int steps;

		Part(long from, long to, int steps) {
			this.from = from;
			this.to = to;
			this.steps = steps;
		}

		static @Nullable Part at(long t) {
			for (Part p : values()) {
				if (t >= p.from && t < p.to) {
					return p;
				}
			}
			return null;
		}
	}

	/** The chance a habit gives way to something else on a given day. */
	static final float CHANGE = 0.2F;
	/** The chance each think that a due step is taken up (Routines thinks once a second). */
	static final float DUE_CHANCE = 0.2F;
	/** (r10) How near the liege's seat must be for its market (blocks), and how often a market step goes there. */
	static final double LIEGE_MARKET = 160.0;
	static final float LIEGE_CHANCE = 0.34F;
	/** (r10) How far the devout go to pray. */
	static final double TEMPLE_RANGE = 160.0;
	/** (r2) Open ground a walk would rather keep off, and how much dearer a step on it is. */
	static final TagKey<Block> OFF_ROAD = BlockTags.DIRT;
	static final float OFF_ROAD_COST = 1.0F;
	/** Plan lines per kind (lang {@code plan.jaymoskingdoms.<kind>.N}). */
	static final int LINES = 2;

	/** One person's day: what each part holds, how many of them are done, and the friend they mean to see. */
	private static final class Plan {
		final long day;
		final Map<Part, List<Routines.Kind>> steps = new HashMap<>();
		final Map<Part, Integer> done = new HashMap<>();
		@Nullable UUID friend;
		@Nullable String friendName;

		Plan(long day) {
			this.day = day;
		}

		Routines.@Nullable Kind due(Part part) {
			List<Routines.Kind> list = steps.get(part);
			int d = done.getOrDefault(part, 0);
			return list == null || d >= list.size() ? null : list.get(d);
		}
	}

	private static final Map<UUID, Plan> PLANS = new HashMap<>();
	private static long pruned = -1L;

	private DayPlans() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PLANS.clear());
	}

	/** Whether {@code v} keeps a plan: a grown townsperson who isn't the ruler. */
	static boolean keeps(Villager v) {
		return !v.isBaby() && !Rulers.is(v);
	}

	/** Today's plan for {@code v}, laid out if it's a new day. */
	private static Plan plan(ServerLevel level, Villager v, List<Villager> folk) {
		long day = level.getOverworldClockTime() / 24000L;
		Plan p = PLANS.get(v.getUUID());
		if (p == null || p.day != day) {
			if (day != pruned) {
				// (yesterday's plans, and those of the dead and gone, let go once a day)
				pruned = day;
				PLANS.values().removeIf(old -> old.day < day);
			}
			p = lay(level, v, folk, day);
			PLANS.put(v.getUUID(), p);
		}
		return p;
	}

	/** Lays out a day: the habits that are theirs (the same seed every day), one or two of them changed today. */
	private static Plan lay(ServerLevel level, Villager v, List<Villager> folk, long day) {
		Plan p = new Plan(day);
		long seed = v.getUUID().getMostSignificantBits() ^ v.getUUID().getLeastSignificantBits();
		RandomSource habit = RandomSource.create(seed);
		RandomSource today = RandomSource.create(seed * 31L + day);
		boolean trade = trade(v);
		for (Part part : Part.values()) {
			if (trade && (part == Part.MORNING || part == Part.AFTERNOON)) {
				// (at their trade those hours)
				continue;
			}
			List<Routines.Kind> pool = pool(v, part);
			List<Routines.Kind> steps = new ArrayList<>();
			for (int i = 0; i < part.steps; i++) {
				Routines.Kind k = pool.get(habit.nextInt(pool.size()));
				if (today.nextFloat() < CHANGE) {
					k = pool.get(today.nextInt(pool.size()));
				}
				if (!steps.isEmpty() && steps.get(steps.size() - 1) == k) {
					k = pool.get((pool.indexOf(k) + 1 + today.nextInt(pool.size() - 1)) % pool.size());
				}
				steps.add(k);
			}
			p.steps.put(part, steps);
		}
		// (the friend they call on today: the one they think best of, now and then another they like)
		Villager best = null;
		int bestRegard = Neighbours.DISLIKE;
		for (Villager o : folk) {
			if (o == v || o.isBaby()) {
				continue;
			}
			int regard = Neighbours.regard(v, o) + (McaCompat.kin(v, o) != McaCompat.STRANGERS ? 2 : 0) + (today.nextInt(3) == 0 ? today.nextInt(3) : 0);
			if (regard > bestRegard) {
				bestRegard = regard;
				best = o;
			}
		}
		if (best != null) {
			p.friend = best.getUUID();
			p.friendName = best.getName().getString();
		}
		return p;
	}

	/** The habits a part of the day draws on, leaning on trade, temper and family. */
	private static List<Routines.Kind> pool(Villager v, Part part) {
		List<Routines.Kind> kinds = new ArrayList<>();
		switch (part) {
			// ((Andy's picks n1 to n5) firewood, washing, something taken to a friend, a call on the sick, a repair: HomeErrands)
			case DAWN -> kinds.addAll(List.of(Routines.Kind.WATER, Routines.Kind.WATER, Routines.Kind.GARDEN, Routines.Kind.SWEEP,
				Routines.Kind.CHORES, Routines.Kind.ANIMALS, Routines.Kind.FIREWOOD, Routines.Kind.WASH, Routines.Kind.MEND));
			case MORNING, AFTERNOON -> kinds.addAll(List.of(Routines.Kind.MARKET, Routines.Kind.CHAT, Routines.Kind.STROLL, Routines.Kind.GARDEN,
				Routines.Kind.CHORES, Routines.Kind.READ, Routines.Kind.SHOP, Routines.Kind.ANIMALS, Routines.Kind.GIFT, Routines.Kind.VISIT,
				Routines.Kind.MEND, Routines.Kind.WASH, Routines.Kind.FIREWOOD));
			case EVENING -> kinds.addAll(List.of(Routines.Kind.FIRE, Routines.Kind.FIRE, Routines.Kind.HOME, Routines.Kind.CHAT, Routines.Kind.CHORES,
				Routines.Kind.READ, Routines.Kind.FIREWOOD, Routines.Kind.VISIT));
		}
		Temperaments.Temperament temper = Temperaments.of(v);
		if (temper != null) {
			switch (temper) {
				case CHEERFUL, KINDHEARTED -> kinds.addAll(part == Part.EVENING ? List.of(Routines.Kind.DANCE, Routines.Kind.CHAT)
					: List.of(Routines.Kind.CHAT, Routines.Kind.GIFT, Routines.Kind.VISIT));
				case GLOOMY, TIMID -> kinds.addAll(List.of(Routines.Kind.HOME, Routines.Kind.READ));
				case SUSPICIOUS -> kinds.add(part == Part.EVENING ? Routines.Kind.HOME : Routines.Kind.WATCH);
				case DEVOUT -> kinds.addAll(List.of(Routines.Kind.PRAY, Routines.Kind.READ));
				case GREEDY -> kinds.addAll(part == Part.EVENING ? List.of(Routines.Kind.CHORES) : List.of(Routines.Kind.MARKET, Routines.Kind.SHOP));
				case PROUD, BRAVE -> kinds.add(part == Part.EVENING ? Routines.Kind.FIRE : Routines.Kind.STROLL);
				case DUTIFUL -> kinds.addAll(List.of(Routines.Kind.CHORES, Routines.Kind.MEND));
				case HOTHEADED, SPITEFUL -> kinds.add(part == Part.EVENING ? Routines.Kind.FIRE : Routines.Kind.MARKET);
			}
		}
		// (trades: a farmer's or shepherd's dawn is the beasts and the garden; a librarian or cleric reads; a parent keeps house)
		String job = job(v);
		switch (job) {
			case "farmer", "shepherd", "butcher", "leatherworker" -> {
				if (part == Part.DAWN) {
					kinds.addAll(List.of(Routines.Kind.ANIMALS, Routines.Kind.GARDEN));
				}
			}
			case "librarian", "cartographer" -> kinds.add(Routines.Kind.READ);
			case "cleric" -> kinds.add(Routines.Kind.PRAY);
			default -> {
			}
		}
		for (String[] f : McaCompat.family(v)) {
			if (f.length > 2 && f[2].startsWith("child")) {
				kinds.addAll(List.of(Routines.Kind.CHORES, Routines.Kind.WASH));
				break;
			}
		}
		return kinds;
	}

	/**
	 * Routines' pick for {@code v} at {@code t}: the plan's due step, bent by the day ({@link #bend}); null when nothing is
	 * due (all of this part done, or not yet its turn this think).
	 */
	static Routines.@Nullable Kind due(ServerLevel level, Faction f, Villager v, List<Villager> folk, long t, RandomSource random) {
		Part part = Part.at(t);
		if (part == null) {
			return null;
		}
		Routines.Kind k = plan(level, v, folk).due(part);
		if (k == null || random.nextFloat() >= DUE_CHANCE) {
			return null;
		}
		return bend(level, f, v, k, part, random);
	}

	/** Whether a step is due for {@code v} now (so its pick isn't taken from what it happens to see round it). */
	static boolean hasDue(ServerLevel level, Villager v, List<Villager> folk, long t) {
		Part part = Part.at(t);
		return part != null && plan(level, v, folk).due(part) != null;
	}

	/** (r3) The day's bends on a step. */
	private static Routines.Kind bend(ServerLevel level, Faction f, Villager v, Routines.Kind k, Part part, RandomSource random) {
		// (a kinsman lying hurt or downed: home to them)
		if (kinHurt(level, v)) {
			return Routines.Kind.HOME;
		}
		// (rain or snow: indoors)
		if (wet(level, v.blockPosition()) && outdoor(k)) {
			Routines.Kind[] in = {Routines.Kind.HOME, Routines.Kind.CHORES, Routines.Kind.READ, Routines.Kind.CHAT};
			return in[random.nextInt(in.length)];
		}
		if (part == Part.MORNING || part == Part.AFTERNOON || part == Part.DAWN) {
			// (market day, or the larder running low: to the market, to buy)
			if ((Customs.marketDay(level, f) || Storage.food(level, f) < Meals.want(f)) && k != Routines.Kind.MARKET && random.nextInt(2) == 0) {
				return Routines.Kind.MARKET;
			}
			// (visitors in town: out to have a look at them)
			if (k != Routines.Kind.WATCH && random.nextInt(3) == 0 && !level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(Routines.CALL_RANGE),
				Visitors::is).isEmpty()) {
				return Routines.Kind.MARKET;
			}
		}
		// (their mood: low, home; high, the fire and company)
		int mood = McaCompat.mood(v);
		if (part == Part.EVENING && mood <= -4 && random.nextInt(2) == 0) {
			return Routines.Kind.HOME;
		}
		if (part == Part.EVENING && mood >= 4 && k == Routines.Kind.HOME) {
			return Routines.Kind.FIRE;
		}
		return k;
	}

	/** A step of {@code v}'s ended (done, or it couldn't be): struck off, the next is due. */
	static void finished(Villager v, Routines.Kind kind, long t) {
		Plan p = PLANS.get(v.getUUID());
		Part part = Part.at(t);
		if (p == null || part == null || p.due(part) == null) {
			return;
		}
		p.done.merge(part, 1, Integer::sum);
	}

	/** The friend {@code v} means to call on today, if they're about. */
	static @Nullable Villager friend(Villager v, List<Villager> folk) {
		Plan p = PLANS.get(v.getUUID());
		if (p == null || p.friend == null) {
			return null;
		}
		for (Villager o : folk) {
			if (o.getUUID().equals(p.friend)) {
				return o;
			}
		}
		return null;
	}

	/** (r10) Where a market step goes: now and then the liege's seat when it's near, else the town's own. */
	static BlockPos market(ServerLevel level, Faction f, RandomSource random) {
		if (f.overlord() >= 0 && random.nextFloat() < LIEGE_CHANCE) {
			Faction liege = Factions.get(level.getServer(), f.overlord());
			if (liege != null && !liege.fallen() && liege.seat().closerThan(f.seat(), LIEGE_MARKET)) {
				return liege.seat();
			}
		}
		return f.seat();
	}

	/** (r10) The realm's nearest temple's altar for a prayer, or null. */
	static @Nullable BlockPos temple(ServerLevel level, Villager v) {
		Temples.Temple t = Temples.nearest(level.getServer(), level, v.blockPosition(), TEMPLE_RANGE);
		return t == null ? null : t.altar();
	}

	/**
	 * (r11) What {@code v} would say of their day: the next thing still to come today, or null. The line names the friend
	 * they mean to see.
	 */
	static @Nullable Component line(ServerLevel level, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return null;
		}
		// (an outing ahead of them today comes first: Outings)
		Component outing = Outings.line(level, v);
		if (outing != null) {
			return outing;
		}
		Plan p = PLANS.get(v.getUUID());
		long t = Royals.timeOfDay(level);
		Part now = Part.at(t);
		if (p == null || now == null) {
			return null;
		}
		for (Part part : Part.values()) {
			if (part.ordinal() < now.ordinal()) {
				continue;
			}
			Routines.Kind k = p.due(part);
			if (k == null) {
				continue;
			}
			String when = part == now ? "now" : "later";
			int n = level.getRandom().nextInt(LINES);
			if (k == Routines.Kind.CHAT && p.friendName != null) {
				return Component.translatable("plan.jaymoskingdoms." + when + ".chat_with." + n, p.friendName);
			}
			return Component.translatable("plan.jaymoskingdoms." + when + "." + k.key() + "." + n);
		}
		return null;
	}

	/** Whether {@code mob} has anything left today to tell of. */
	static boolean has(ServerLevel level, Mob mob) {
		return line(level, mob) != null;
	}

	private static boolean trade(Villager v) {
		return !v.getVillagerData().profession().is(VillagerProfession.NONE) && !v.getVillagerData().profession().is(VillagerProfession.NITWIT);
	}

	private static String job(Villager v) {
		return net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
	}

	/**
	 * (r2) The same way each day, by the roads: a calm townsperson's path counts open ground ({@link #OFF_ROAD}) dearer by
	 * {@link #OFF_ROAD_COST}, so it keeps to paths, streets and floors where they go, and cuts across only when late,
	 * frightened or in a fight. The way found is the same from one day to the next, as the ground is.
	 */
	public static void roads(@Nullable Mob mob, Node[] next, int count) {
		if (!(mob instanceof Villager v) || v.isBaby() || !(v.level() instanceof ServerLevel level) || v.getTarget() != null
			|| Comrades.target(v) != null || Emergencies.hurrying(v) || Frights.scared(v.getUUID()) || Frights.afraid(v.getUUID())
			|| McaCompat.panicking(v) || NpcStamina.late(v, NpcStamina.LATE_FROM)) {
			return;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < count; i++) {
			Node n = next[i];
			if (n == null || n.costMalus < 0.0F) {
				continue;
			}
			at.set(n.x, n.y - 1, n.z);
			if (Loaded.made(level, at) && level.getBlockState(at).is(OFF_ROAD)) {
				n.costMalus += OFF_ROAD_COST;
			}
		}
	}

	/** Rain or snow falling where they stand (a biome where it falls, the sky open above). */
	static boolean wet(ServerLevel level, BlockPos at) {
		if (!level.isRaining()) {
			return false;
		}
		Holder<Biome> biome = level.getBiome(at);
		return biome.value().hasPrecipitation() && level.canSeeSky(at.above());
	}

	/** Steps taken out of doors. */
	private static boolean outdoor(Routines.Kind k) {
		return switch (k) {
			case WATER, GARDEN, MARKET, STROLL, FIRE, ANIMALS, DANCE, WATCH, SWEEP, PRAY -> true;
			default -> false;
		};
	}

	/** One of {@code v}'s family near, hurt or downed. */
	private static boolean kinHurt(ServerLevel level, Villager v) {
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(Routines.CALL_RANGE * 2), o -> o != v && o.isAlive())) {
			if ((Downed.isDowned(o) || o.getHealth() < o.getMaxHealth() * 0.5F) && McaCompat.kin(v, o) != McaCompat.STRANGERS) {
				return true;
			}
		}
		return false;
	}
}
