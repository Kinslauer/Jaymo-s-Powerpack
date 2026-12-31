package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.454) Andy: "you should be able to ask villagers where certain things in town are in the talk option, such as if
 * you need a doctor, or a butcher"; "move some of these options to the interact menu". MCA's Interact page has Ask the Way,
 * which opens a page of places (client {@code McaScreensMixin}/{@code McaWayPageMixin}; each sends {@link #COMMAND}):
 * a healer (a cleric), a butcher, a smith (armourer, weaponsmith or toolsmith), a tailor (a grown shepherd), the tavern,
 * the stables, and whoever rules here. (0.7.498) And a money changer, or someone who still takes emeralds. And the town's well,
 * and the nearest spring in the hills ({@link Wells}). The villager finds the nearest in their town and:
 * <ul>
 * <li>turns to face it and tells you who and where ("about 40 paces to the north-east"), and if the one you want is abed;</li>
 * <li>or, if they think well of you ({@link #GUIDE_HEARTS}) or they're a child, and it isn't far ({@link #GUIDE_RANGE}),
 * walks you there, waiting when you fall behind, and says so when you've arrived. A town's guards and office-holders
 * keep their posts and only point.</li>
 * </ul>
 * (Andy, 2026-11-27: finished buildings are no longer told in chat) And What's New?: they point you to the newest thing the
 * town has put up this past week, or to what the builders are putting up now ({@link BuildNews}).
 * One who bears you real ill will ({@link #REFUSE_HEARTS}) tells you to find it yourself. Asking needs a shared tongue
 * (a foreigner gets a shrug, {@link Languages}).
 * <p>(2026-12-09) Andy: "I asked for an npc to lead me to the butcher, and he accepted, but didnt move anywhere. then said
 * this is far as he can go. If they refuse because it's night or something they should say so." The talk went back to the
 * wheel after "Follow me", the guide waited on the menu, and that wait ran down his stuck clock, so he gave up on his
 * first step. Now: "Follow me" ends the talk and the menu wait counts for nothing; the walk target is held each tick with
 * the path remade when it leads elsewhere, and another way is tried before giving up; anyone free and not cold to you
 * walks you ({@link #whyNot}: a post, dislike, work in hand, a child after dark, a grown one turning in); every refusal
 * and every walk cut short says why ({@code nowalk.*}, {@code stop.*}) and points the rest of the way; a word now and
 * then on the way; and at the end the one you came for turns to greet you, followed if they'd moved off.
 * <p>(Andy 2026-12-18, picks h1-h4) And Your Home: in their own town they point or walk you to their house, away from it
 * they tell you which way their town lies, and a freed captive may not know ({@link HomeWay}). That one needs no shared
 * tongue: they point, and the rest is heard word by word ({@link Languages#SIMPLE_COMMANDS}).
 */
public final class Directions {
	/** MCA's command from a place on Interact's Ask the Way page ({@code way.<place>}). */
	public static final String COMMAND = "way.";

	/** How far from the one you ask they know the town's folk and buildings (blocks). */
	static final double FIND_RANGE = 128.0;
	/**
	 * Their hearts with you at which they'll walk you over, and below which they won't help at all. (Andy 2026-12-09, g3)
	 * Anyone not cold to you walks you, if they're free.
	 */
	static final int GUIDE_HEARTS = 0, REFUSE_HEARTS = -15;
	/** The farthest they'll walk you (blocks); nearer than this they just point at it. */
	static final double GUIDE_RANGE = 96.0, POINT_ONLY = 10.0;
	/** They wait once you're this far behind, give up once you're this far, and you've arrived this close. */
	static final double WAIT_RANGE = 7.0, LOSE_RANGE = 32.0, ARRIVE_RANGE = 4.0;
	/** Walking speed (walk-target speed), and how often the walk target is set again (ticks). */
	static final float LEAD_SPEED = 0.55F;
	static final int RETARGET_TICKS = 10;
	/** They wait this long for you to close the menu before setting off; the longest walk; how often they call you on (ticks). */
	static final int START_TICKS = 30, LEAD_TICKS = 20 * 120, HURRY_TICKS = 20 * 6;
	/** No closer to it for this long and they point you the rest of the way (ticks); halfway there they try another way. */
	static final int STUCK_TICKS = 20 * 12;
	/** (2026-12-09) The longest they wait for you to shut a menu before giving it up, and how often they chat on the way (ticks). */
	static final int MENU_WAIT_TICKS = 20 * 20, CHAT_TICKS = 20 * 14;
	/** (g7) How near a building must be (blocks) for them to name it as you pass. */
	static final double PASS_RANGE = 12.0;
	/** How long they try another way round before going at it straight again (ticks). */
	static final int AROUND_TICKS = 20 * 3;
	/** (2026-12-09, g8) How long the one you came to see looks at you (ticks); a person moved this far from the spot is followed (blocks). */
	static final int GREET_TICKS = 60;
	static final double FOLLOW_MOVED = 5.0;
	/** Lines a guide says on the way ({@code directions.jaymoskingdoms.chat.N}). */
	static final int CHAT_LINES = 9;
	/** How long they stand facing it when they point (ticks). */
	static final int POINT_TICKS = 50;
	/** Distances in their words: a stone's throw under this, a long walk over that (blocks); paces are rounded to this. */
	static final double NEAR = 14.0, FAR = 160.0;
	static final int ROUND_TO = 5;
	/** Lines per kind. */
	static final int LINES = 3;

	/** What can be asked after. */
	enum Place {
		HEALER("healer", ResourceKey.create(net.minecraft.core.registries.Registries.VILLAGER_PROFESSION, JaymosKingdoms.id("healer")), VillagerProfession.CLERIC),
		BUTCHER("butcher", VillagerProfession.BUTCHER),
		SMITH("smith", VillagerProfession.ARMORER, VillagerProfession.WEAPONSMITH, VillagerProfession.TOOLSMITH),
		TAILOR("tailor", VillagerProfession.SHEPHERD),
		TAVERN("tavern"),
		/** (Andy, 2026-12-27: "you can also still ask npcs the way, and they'll tell you if so inclined") the storefronts, by their kind */
		GENERAL("general"), BAKERY("bakery"), APOTHECARY("apothecary"), ARMS("arms"), PAWN("pawn"), BOOKS("books"), JEWELS("jewels"),
		/** the great travelling shop, while it camps outside the town ({@link CaravanHall}) */
		HALL("hall"),
		STABLES("stables"),
		RULER("ruler"),
		/** (0.7.498) a money changer, and someone who still takes emeralds ({@link MoneyTalk}) */
		CHANGER("changer"),
		EMERALDS("emeralds"),
		/** what the town has built lately ({@link BuildNews}) */
		NEWS("news"),
		/** (Andy's water picks a1 and a3) the town's well, and the nearest spring ({@link Wells}) */
		WELL("well"),
		SPRING("spring"),
		/** (Andy 2026-12-18, h1) their own home ({@link HomeWay}) */
		HOME(HomeWay.KEY);

		/** The storefront this is, or null. */
		@Nullable StoreKind store() {
			return switch (this) {
				case GENERAL -> StoreKind.GENERAL;
				case BAKERY -> StoreKind.BAKER;
				case APOTHECARY -> StoreKind.APOTHECARY;
				case ARMS -> StoreKind.ARMS;
				case PAWN -> StoreKind.PAWN;
				case BOOKS -> StoreKind.BOOKS;
				case JEWELS -> StoreKind.JEWELS;
				case TAILOR -> StoreKind.TAILOR;
				default -> null;
			};
		}

		final String key;
		final List<ResourceKey<VillagerProfession>> jobs;

		@SafeVarargs
		Place(String key, ResourceKey<VillagerProfession>... jobs) {
			this.key = key;
			this.jobs = List.of(jobs);
		}

		static @Nullable Place of(String answer) {
			for (Place p : values()) {
				if (p.key.equals(answer)) {
					return p;
				}
			}
			return null;
		}
	}

	/** Where they found it: a spot, and the one there (if it's a person), named for the telling. */
	record Found(BlockPos pos, @Nullable Entity who, Component name) {
	}

	private record Point(Vec3 at, long until) {
	}

	/** (2026-12-09, g8) The one you were brought to, looking you over for a moment. */
	private record Greet(UUID player, long until) {
	}

	private static final class Lead {
		final UUID player;
		final Place place;
		/** Where they're taking you; it follows the one you're going to see if they've moved off ({@link #who}). */
		BlockPos to;
		final Component name;
		/** The one you asked after, if it's a person. */
		final @Nullable UUID who;
		/** Set off by day: dusk falling on the way sends a child home ({@link #step}). */
		final boolean byDay;
		final long asked;
		/** When the walk proper began (after the menu shut), and the latest it runs to. */
		long started, until;
		long hurried = Long.MIN_VALUE / 2, nearer, chatted;
		double nearest = Double.MAX_VALUE;
		int retarget;
		boolean walking, triedAnother;
		/** (g7) Buildings already named on the way. */
		final java.util.Set<String> named = new java.util.HashSet<>();
		/** Another way round being tried: a spot off the straight way, till this time. */
		@Nullable BlockPos around;
		long aroundUntil;

		Lead(UUID player, Place place, BlockPos to, Component name, @Nullable UUID who, boolean byDay, long now) {
			this.player = player;
			this.place = place;
			this.to = to;
			this.name = name;
			this.who = who;
			this.byDay = byDay;
			this.asked = now;
			this.started = now;
			this.nearer = now;
			this.chatted = now;
			this.until = now + LEAD_TICKS;
		}
	}

	/** Who is walking whom where, and who is standing pointing. */
	private static final Map<Villager, Lead> LEADS = new WeakHashMap<>();
	private static final Map<Villager, Point> POINTING = new WeakHashMap<>();
	private static final Map<net.minecraft.world.entity.Mob, Greet> GREETING = new WeakHashMap<>();

	private Directions() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Directions::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LEADS.clear();
			POINTING.clear();
			GREETING.clear();
		});
	}

	/** Any villager but a ship's crew can be asked the way. */
	public static boolean offers(Villager v) {
		return v.isAlive() && !Crewmen.tagged(v);
	}

	/** {@code v} turns and points at {@code at} for a moment ({@link HomeWay}). */
	static void pointAt(Villager v, Vec3 at) {
		POINTING.put(v, new Point(at, v.level().getGameTime() + POINT_TICKS));
	}

	/** {@code v} is walking someone somewhere or pointing the way (their day's routine leaves them be). */
	public static boolean guiding(Villager v) {
		return LEADS.containsKey(v) || POINTING.containsKey(v);
	}

	// ---- the asking ---------------------------------------------------------------------------------------------------

	/**
	 * {@code player} picked {@code answer} from Ask the Way on {@code v}: what they say (in MCA's chat, so it stays to be
	 * read back), or null if it wasn't one of ours.
	 */
	public static @Nullable Component answer(ServerPlayer player, Villager v, String answer) {
		Place place = Place.of(answer);
		if (place == null || !(v.level() instanceof ServerLevel level)) {
			return null;
		}
		RandomSource random = level.getRandom();
		if (McaBridge.heartsOf(v, player) < REFUSE_HEARTS) {
			RefusalHints.hint(player, v, RefusalHints.Cause.DISLIKE);
			return Component.translatable(line("refuse", random));
		}
		if (LEADS.containsKey(v)) {
			return Component.translatable(line("already", random));
		}
		if (place == Place.NEWS) {
			return news(level, v, random);
		}
		if (place == Place.HOME) {
			// (away from home, or with none: which way it lies, or that they don't know)
			Component away = HomeWay.answer(level, player, v, random);
			if (away != null) {
				return away;
			}
		}
		Found found = find(level, v, place);
		if (found == null) {
			return Component.translatable("directions.jaymoskingdoms.none." + place.key);
		}
		if (found.who() == v) {
			return Component.translatable(line("self", random));
		}
		if (Liars.lies(v, Liars.Kind.LEAD)) {
			// a false lead: pointed the wrong way, and a sharp ear hears it in the telling
			Liars.tell(player, v, Liars.Kind.LEAD);
			return point(v, place, Liars.misdirect(found, v), random, "point");
		}
		double far = Math.sqrt(found.pos().distToCenterSqr(v.position()));
		boolean asleep = found.who() instanceof PathfinderMob m && m.isSleeping();
		if (place == Place.HOME && !Languages.understands(player, v)) {
			// (h4) no shared tongue: they turn and point at their house, and the rest is in their tongue
			Component told = point(v, place, found, random, "point");
			return HomeWay.gestured(player, v, Component.translatable("directions.jaymoskingdoms.home.gesture",
				heading(v.position(), Vec3.atCenterOf(found.pos()))), told);
		}
		if (far <= POINT_ONLY || asleep) {
			return point(v, place, found, random, asleep ? "asleep" : "point");
		}
		// (Andy 2026-12-09) one who won't walk you says why, then points the way
		String why = far > GUIDE_RANGE ? "far" : whyNot(level, v, player);
		if (why == null) {
			LEADS.put(v, new Lead(player.getUUID(), place, found.pos(), found.name(), found.who() == null ? null : found.who().getUUID(),
				!Homes.bedtime(level), level.getGameTime()));
			POINTING.remove(v);
			// (g1) their "Follow me" is the last word of the talk: no going back to the wheel, they set off as you step away
			Conversations.ends(player, v);
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, v.isBaby() ? 1.4F : 1.0F);
			return Component.translatable(line(place, "guide", random), found.name());
		}
		return Component.translatable(line("nowalk." + why, random)).append(" ").append(point(v, place, found, random, "point"));
	}

	/**
	 * Why {@code v} won't walk {@code player} over (Andy 2026-12-09): a post to keep, no liking for them, work in hand, a
	 * child out after dark, a grown one turning in for the night; null if they will.
	 */
	static @Nullable String whyNot(ServerLevel level, Villager v, ServerPlayer player) {
		if (v.isSleeping() || Downed.isDowned(v)) {
			return "bed";
		}
		if (v instanceof Worker w && w.role() >= 0 && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER || w.role() == Folk.KING
			|| w.role() == Folk.LORD || w.role() == Folk.CHIEF) || Rulers.is(v) || McaCompat.isGuard(v) || Downed.isGuard(v)) {
			return "post";
		}
		String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (job.equals("guard") || job.equals("archer")) {
			return "post";
		}
		if (!v.isBaby() && McaBridge.heartsOf(v, player) < GUIDE_HEARTS) {
			return "dislike";
		}
		if (v.isBaby() && Homes.bedtime(level)) {
			return "dark";
		}
		if (!v.isBaby() && v.getBrain().isActive(net.minecraft.world.entity.schedule.Activity.REST)) {
			return "bed";
		}
		return busy(v) ? "busy" : null;
	}

	/** {@code v} has something in hand they can't leave (talking with you doesn't count: they're talking to you). */
	static boolean busy(Villager v) {
		if (v.getTarget() != null || Comrades.target(v) != null) {
			return true;
		}
		NpcTasks.Task task = NpcTasks.of(v);
		if (task == null) {
			return false;
		}
		String k = task.key();
		return k.startsWith("work.") || k.startsWith("chore.") || k.startsWith("water.") || BUSY.contains(k);
	}

	/** {@link NpcTasks} keys that keep someone from walking you over. */
	private static final java.util.Set<String> BUSY = java.util.Set.of("fighting", "fleeing", "tending", "bearing", "burying", "arresting",
		"unmasking", "looting", "hunting", "mending", "butchering", "cooking", "delivering", "drilling", "sharpening", "tanner.round",
		"following", "staying", "riding", "playing", "grieving", "sheltering");

	/** They turn to face it; what they say of where it is. */
	private static Component point(Villager v, Place place, Found found, RandomSource random, String kind) {
		Vec3 at = Vec3.atCenterOf(found.pos());
		POINTING.put(v, new Point(at, v.level().getGameTime() + POINT_TICKS));
		double far = Math.sqrt(found.pos().distToCenterSqr(v.position()));
		if (far <= POINT_ONLY) {
			return Component.translatable(line(place, "close", random), found.name());
		}
		return Component.translatable(line(place, kind, random), found.name(), distance(far), heading(v.position(), at));
	}

	/** What's New?: the newest building they've put up (when, and where), or what's going up now, or nothing. */
	private static Component news(ServerLevel level, Villager v, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.around(server, level, v.blockPosition(), FIND_RANGE);
		if (f == null) {
			return Component.translatable(line("news.none", random));
		}
		long now = level.getGameTime();
		Works.Built b = BuildNews.newest(server, f, now);
		if (b != null) {
			return told(v, BuildNews.middle(b.min(), b.max()), random, "news.built", BuildNews.name(b.entry()), BuildNews.when(now, b.finished()));
		}
		Works.Project p = BuildNews.underway(server, f);
		if (p != null) {
			return told(v, Vec3.atCenterOf(p.origin()), random, "news.building", BuildNews.name(p.entry()), Component.empty());
		}
		return Component.translatable(line("news.none", random));
	}

	/** They turn to face {@code at} and tell of {@code what} there ({@code kind}: name, how far, which way, when). */
	private static Component told(Villager v, Vec3 at, RandomSource random, String kind, Component what, Component when) {
		POINTING.put(v, new Point(at, v.level().getGameTime() + POINT_TICKS));
		double far = at.distanceTo(v.position());
		if (far <= POINT_ONLY) {
			return Component.translatable(line(kind + ".here", random), what, when);
		}
		return Component.translatable(line(kind, random), what, distance(far), heading(v.position(), at), when);
	}

	// ---- finding it ---------------------------------------------------------------------------------------------------

	/** The nearest {@code place} to {@code v} in their town, or null if there's none. */
	static @Nullable Found find(ServerLevel level, Villager v, Place place) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.around(server, level, v.blockPosition(), FIND_RANGE);
		StoreKind store = place.store();
		if (store != null) {
			Works.Built b = f == null ? null : CivicHalls.nearestBuilt(server, f, store.id, v.blockPosition());
			if (b != null && middle(b).distSqr(v.blockPosition()) <= FIND_RANGE * FIND_RANGE * 4) {
				// (to its front, where the hatch is)
				return new Found(Storefronts.front(b).out(), null, Component.translatable("directions.jaymoskingdoms.the." + place.key));
			}
			// (none of their own: the caravan hall's, if it's camped outside)
			CaravanHall.Visit hall = f == null || !CaravanHall.deals(store) ? null : CaravanHall.at(level, f);
			if (hall != null) {
				return new Found(hall.door(), null, Component.translatable("directions.jaymoskingdoms.the.hall"));
			}
			if (place != Place.TAILOR) {
				return null;
			}
		}
		switch (place) {
			case TAVERN, STABLES -> {
				if (f == null) {
					return null;
				}
				String entry = place == Place.TAVERN ? Planner.TAVERN : "stable";
				Works.Built b = Works.of(server, f.id()).built().stream().filter(x -> x.entry().equals(entry) && x.ruined() == 0)
					.min(Comparator.comparingDouble(x -> middle(x).distSqr(v.blockPosition()))).orElse(null);
				return b == null || middle(b).distSqr(v.blockPosition()) > FIND_RANGE * FIND_RANGE * 4 ? null
					: new Found(middle(b), null, Component.translatable("directions.jaymoskingdoms.the." + place.key));
			}
			case HALL -> {
				CaravanHall.Visit hall = f == null ? null : CaravanHall.at(level, f);
				return hall == null ? null : new Found(hall.door(), null, Component.translatable("directions.jaymoskingdoms.the.hall"));
			}
			case RULER -> {
				if (f == null || f.leader().isEmpty()) {
					return null;
				}
				PathfinderMob ruler = Rulers.of(level, f);
				if (ruler != null && ruler.distanceToSqr(v) <= FIND_RANGE * FIND_RANGE * 4) {
					return new Found(ruler.blockPosition(), ruler, ruler.getName());
				}
				// (away from home: their seat, then)
				return new Found(f.seat(), null, Component.translatable("directions.jaymoskingdoms.the.seat"));
			}
			case WELL -> {
				if (f == null) {
					return null;
				}
				Works.Built b = Wells.nearest(level, f, v.blockPosition(), false);
				if (b == null || Wells.middle(b).distSqr(v.blockPosition()) > FIND_RANGE * FIND_RANGE * 4) {
					return null;
				}
				// (a fouled one is named so: "the well, but it's fouled")
				return new Found(Wells.middle(b), null, Component.translatable(Wells.fouled(level, b)
					? "directions.jaymoskingdoms.the.fouled_well" : "directions.jaymoskingdoms.the.well"));
			}
			case HOME -> {
				// (h1) in their own town: their house (HomeWay.answer has told of it when they're away)
				return HomeWay.house(level, v);
			}
			case SPRING -> {
				BlockPos rock = Wells.nearestSpring(level, v.blockPosition(), Wells.SPRING_FAR);
				return rock == null ? null : new Found(rock.above(), null, Component.translatable("directions.jaymoskingdoms.the.spring"));
			}
			case CHANGER, EMERALDS -> {
				// (0.7.498) wandering traders count too
				net.minecraft.world.entity.npc.villager.AbstractVillager best = MoneyTalk.nearest(level, v,
					place == Place.CHANGER ? MoneyTalk::changer : MoneyTalk::keeper);
				if (best == null) {
					return null;
				}
				Component name = Component.translatable("directions.jaymoskingdoms.who." + place.key, best.getName());
				return new Found(best instanceof Villager o ? workplace(level, o) : best.blockPosition(), best, name);
			}
			default -> {
				AABB box = v.getBoundingBox().inflate(FIND_RANGE, 32.0, FIND_RANGE);
				List<Villager> folk = level.getEntitiesOfClass(Villager.class, box,
					o -> o.isAlive() && !o.isBaby() && !Downed.isDowned(o) && place.jobs.stream().anyMatch(j -> o.getVillagerData().profession().is(j)));
				Villager best = null;
				double bestD = Double.MAX_VALUE;
				for (Villager o : folk) {
					double d = o == v ? -1.0 : o.distanceToSqr(v);
					if (d < bestD) {
						best = o;
						bestD = d;
					}
				}
				if (best == null) {
					return null;
				}
				Component name = Component.translatable("directions.jaymoskingdoms.who." + place.key, best.getName());
				return new Found(workplace(level, best), best, name);
			}
		}
	}

	/** Where to find {@code o}: at their workstation while it's near them, else where they stand. */
	private static BlockPos workplace(ServerLevel level, Villager o) {
		Optional<GlobalPos> site = o.getBrain().getMemory(MemoryModuleType.JOB_SITE);
		if (site.isPresent() && site.get().dimension() == level.dimension() && site.get().pos().distSqr(o.blockPosition()) <= 48.0 * 48.0) {
			return site.get().pos();
		}
		return o.blockPosition();
	}

	private static BlockPos middle(Works.Built b) {
		return new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2);
	}

	// ---- their words ----------------------------------------------------------------------------------------------------

	private static String line(String kind, RandomSource random) {
		return "directions.jaymoskingdoms." + kind + "." + random.nextInt(LINES);
	}

	/** Lines of their own for showing you their house ({@code directions.jaymoskingdoms.home.<kind>.N}). */
	private static final java.util.Set<String> HOME_KINDS = java.util.Set.of("point", "close", "guide", "arrive", "rest", "chat",
		"walk.on", "walk.far", "walk.never");

	/** {@link #line(String, RandomSource)}, in the words for {@code place}: their own house has its own. */
	private static String line(Place place, String kind, RandomSource random) {
		return place == Place.HOME && HOME_KINDS.contains(kind) ? line("home." + kind, random) : line(kind, random);
	}

	/** A speech bubble over them, for the asker alone. */
	private static void say(Villager v, ServerPlayer player, Component words) {
		if (v.level() instanceof ServerLevel level) {
			Speech.sayTo(level, v, player, words, Speech.WHITE);
		}
	}

	/** "a stone's throw", "about 40 paces", "a fair walk". */
	static Component distance(double blocks) {
		if (blocks < NEAR) {
			return Component.translatable("directions.jaymoskingdoms.dist.near");
		}
		if (blocks > FAR) {
			return Component.translatable("directions.jaymoskingdoms.dist.far");
		}
		long paces = Math.max(ROUND_TO, Math.round(blocks / ROUND_TO) * ROUND_TO);
		return Component.translatable("directions.jaymoskingdoms.dist.paces", paces);
	}

	/** The compass point from {@code from} to {@code to} (north is -z). */
	static Component heading(Vec3 from, Vec3 to) {
		double dx = to.x - from.x, dz = to.z - from.z;
		// (0 = north, clockwise in eighths)
		double angle = Math.toDegrees(Math.atan2(dx, -dz));
		int eighth = (int)Math.floorMod(Math.round(angle / 45.0), 8);
		String[] points = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
		return Component.translatable("directions.jaymoskingdoms.dir." + points[eighth]);
	}

	// ---- walking you there -------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!POINTING.isEmpty()) {
			POINTING.entrySet().removeIf(e -> {
				Villager v = e.getKey();
				if (!v.isAlive() || v.level().getGameTime() > e.getValue().until() || v.getTarget() != null) {
					return true;
				}
				v.getNavigation().stop();
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				Vec3 at = e.getValue().at();
				v.getLookControl().setLookAt(at.x, v.getEyeY(), at.z, 30.0F, 30.0F);
				return false;
			});
		}
		if (!LEADS.isEmpty()) {
			LEADS.entrySet().removeIf(e -> {
				if (step(server, e.getKey(), e.getValue())) {
					return false;
				}
				ServerPlayer p = server.getPlayerList().getPlayer(e.getValue().player);
				if (p != null) {
					OpenTopics.close(e.getKey(), p, OpenTopics.Kind.WALK);
				}
				return true;
			});
		}
		if (!GREETING.isEmpty()) {
			GREETING.entrySet().removeIf(e -> {
				net.minecraft.world.entity.Mob m = e.getKey();
				ServerPlayer p = server.getPlayerList().getPlayer(e.getValue().player());
				if (p == null || !m.isAlive() || p.level() != m.level() || m.level().getGameTime() > e.getValue().until()) {
					return true;
				}
				m.getLookControl().setLookAt(p, 30.0F, 30.0F);
				return false;
			});
		}
	}

	/** One tick of {@code v} walking someone over: false once it's over, and they've always said why (Andy 2026-12-09). */
	private static boolean step(MinecraftServer server, Villager v, Lead lead) {
		ServerPlayer player = server.getPlayerList().getPlayer(lead.player);
		if (player == null || !v.isAlive() || player.level() != v.level() || !player.isAlive() || Downed.isDowned(v) || v.isSleeping()) {
			// (gone, or out of it: nobody to tell)
			return false;
		}
		ServerLevel level = (ServerLevel) v.level();
		long now = level.getGameTime();
		RandomSource random = v.getRandom();
		if (!lead.walking) {
			if (now - lead.asked < START_TICKS || McaCompat.busy(v)) {
				// (waiting for you to shut the menu: none of it counts against the walk)
				v.getNavigation().stop();
				v.getLookControl().setLookAt(player, 30.0F, 30.0F);
				if (now - lead.asked <= MENU_WAIT_TICKS) {
					return true;
				}
				return stop(v, player, lead, random, "wait");
			}
			lead.walking = true;
			lead.started = now;
			lead.nearer = now;
			lead.chatted = now;
			lead.until = now + LEAD_TICKS;
			// (talk to them on the way and the talk is about the walk: OpenTopics)
			OpenTopics.open(v, player, OpenTopics.Kind.WALK, lead.name);
			if (!v.isBaby() && level.isDarkOutside()) {
				// (g2) after dark, a light if they have one about them
				NightLights.lightOwn(v);
			}
		}
		if (McaCompat.busy(v)) {
			// (stopped for a word on the way: none of it counts against the walk)
			v.getNavigation().stop();
			lead.nearer = now;
			lead.until = Math.max(lead.until, now + HURRY_TICKS);
			return true;
		}
		if (v.getTarget() != null || Comrades.target(v) != null) {
			return stop(v, player, lead, random, "trouble");
		}
		if (Frights.afraid(v.getUUID()) || McaCompat.panicking(v)) {
			return stop(v, player, lead, random, "scared");
		}
		if (v.isBaby() && lead.byDay && Homes.bedtime(level)) {
			// (g2) dusk fell on the way: a child goes home
			return stop(v, player, lead, random, "dark");
		}
		follow(level, lead);
		Vec3 to = Vec3.atCenterOf(lead.to);
		double there = Math.min(v.position().distanceTo(to), player.position().distanceTo(to));
		if (there <= ARRIVE_RANGE) {
			arrive(level, v, player, lead, random);
			return false;
		}
		double behind = v.distanceTo(player);
		if (behind > LOSE_RANGE) {
			say(v, player, Component.translatable(line("lost", random)));
			return false;
		}
		if (now > lead.until) {
			return stop(v, player, lead, random, "time");
		}
		if (now - lead.nearer > STUCK_TICKS) {
			// (g6) no way through, even after trying another
			return stop(v, player, lead, random, "blocked");
		}
		if (behind > WAIT_RANGE) {
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (now - lead.hurried >= HURRY_TICKS) {
				lead.hurried = now;
				say(v, player, Component.translatable(line("hurry", random)));
			}
			// (waiting isn't being stuck)
			lead.nearer = now;
			return true;
		}
		double d = v.position().distanceTo(to);
		if (d < lead.nearest - 0.5) {
			lead.nearest = d;
			lead.nearer = now;
			lead.triedAnother = false;
		}
		walk(v, lead, now);
		if (now - lead.chatted >= CHAT_TICKS) {
			// (g7) a word on the way: what you're passing, or of the one you're going to
			lead.chatted = now + random.nextInt(CHAT_TICKS / 2);
			Component passing = passing(level, v, lead);
			say(v, player, passing != null ? passing : lead.place == Place.HOME ? Component.translatable(line(Place.HOME, "chat", random))
				: Component.translatable("directions.jaymoskingdoms.chat." + random.nextInt(CHAT_LINES), lead.name));
		}
		return true;
	}

	/**
	 * They keep walking it: the walk target held every tick (so nothing else's sets one in between), and the path made
	 * afresh whenever the one they're on doesn't lead there; halfway to giving up, they try another way round.
	 */
	private static void walk(Villager v, Lead lead, long now) {
		if (!lead.triedAnother && now - lead.nearer > STUCK_TICKS / 2) {
			lead.triedAnother = true;
			// (round the other side: a spot a few blocks off the straight way, for a few seconds)
			RandomSource random = v.getRandom();
			lead.around = v.blockPosition().offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
			lead.aroundUntil = now + AROUND_TICKS;
			v.getNavigation().stop();
			lead.retarget = 0;
		}
		if (lead.around != null && (now > lead.aroundUntil || v.blockPosition().distSqr(lead.around) <= 4.0)) {
			lead.around = null;
			lead.retarget = 0;
		}
		BlockPos goal = lead.around != null ? lead.around : lead.to;
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(goal, LEAD_SPEED, 2));
		BlockPos heading = v.getNavigation().getTargetPos();
		if (--lead.retarget <= 0 && (v.getNavigation().isDone() || heading == null || heading.distSqr(goal) > 9.0)) {
			lead.retarget = RETARGET_TICKS;
			v.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, LEAD_SPEED * 1.6);
		}
	}

	/** (g7) A building of the town they're walking you past, not yet named on this walk, in their words; null if none. */
	private static @Nullable Component passing(ServerLevel level, Villager v, Lead lead) {
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), FIND_RANGE);
		if (f == null) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			BlockPos mid = middle(b);
			String spot = b.entry() + "@" + mid.asLong();
			if (b.ruined() == 0 && mid.distSqr(v.blockPosition()) <= PASS_RANGE * PASS_RANGE && lead.named.add(spot)) {
				return Component.translatable(line("pass", v.getRandom()), BuildNews.name(b.entry()), heading(v.position(), Vec3.atCenterOf(mid)));
			}
		}
		return null;
	}

	/** (g8) The one you're going to see has moved off from where they were: the walk goes to where they are now. */
	private static void follow(ServerLevel level, Lead lead) {
		if (lead.who == null || level.getGameTime() % RETARGET_TICKS != 0) {
			return;
		}
		Entity who = level.getEntity(lead.who);
		if (who != null && who.isAlive() && who.blockPosition().distSqr(lead.to) > FOLLOW_MOVED * FOLLOW_MOVED
			&& who.distanceToSqr(Vec3.atCenterOf(lead.to)) < GUIDE_RANGE * GUIDE_RANGE) {
			lead.to = who.blockPosition();
			lead.nearest = Double.MAX_VALUE;
		}
	}

	/** (g8) There: they hand you over to the one you came for, who turns to greet you, and go back to their day. */
	private static void arrive(ServerLevel level, Villager v, ServerPlayer player, Lead lead, RandomSource random) {
		Vec3 to = Vec3.atCenterOf(lead.to);
		Entity who = lead.who == null ? null : level.getEntity(lead.who);
		if (who instanceof net.minecraft.world.entity.Mob m && m.isAlive() && !m.isSleeping() && m.distanceTo(player) < 16.0) {
			say(v, player, Component.translatable(line("arrive.who", random), lead.name, m.getName()));
			GREETING.put(m, new Greet(player.getUUID(), level.getGameTime() + GREET_TICKS));
			Speech.sayTo(level, m, player, Component.translatable(line("greet", random)), Speech.WHITE);
			POINTING.put(v, new Point(m.position(), level.getGameTime() + POINT_TICKS));
			return;
		}
		say(v, player, Component.translatable(line(lead.place, "arrive", random), lead.name));
		POINTING.put(v, new Point(to, level.getGameTime() + POINT_TICKS));
	}

	/**
	 * (Andy 2026-12-09) {@code player} answered {@code v}'s walk topic in a talk on the way ({@link OpenTopics}): lead on
	 * (the talk ends, the walk goes on), how much further, or never mind (the walk's over).
	 */
	static void walkAnswer(ServerPlayer player, Villager v, String part) {
		Lead lead = LEADS.get(v);
		RandomSource random = v.getRandom();
		if (lead == null || !lead.player.equals(player.getUUID())) {
			OpenTopics.close(v, player);
			return;
		}
		switch (part) {
			case "on" -> {
				Conversations.ends(player, v);
				McaCompat.talkSay(v, player, Component.translatable(line(lead.place, "walk.on", random), lead.name));
			}
			case "far" -> {
				Vec3 to = Vec3.atCenterOf(lead.to);
				McaCompat.talkSay(v, player, Component.translatable(line(lead.place, "walk.far", random), lead.name,
					distance(to.distanceTo(v.position())), heading(v.position(), to)));
			}
			case "never" -> {
				LEADS.remove(v);
				OpenTopics.close(v, player);
				v.getNavigation().stop();
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				McaCompat.talkSay(v, player, Component.translatable(line(lead.place, "walk.never", random), lead.name));
			}
			default -> {
			}
		}
	}

	/** The walk ends short of it: they say why ({@code why}), and point you the rest of the way. False, for {@link #step}. */
	private static boolean stop(Villager v, ServerPlayer player, Lead lead, RandomSource random, String why) {
		v.getNavigation().stop();
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		Component rest = point(v, lead.place, new Found(lead.to, null, lead.name), random, "rest");
		say(v, player, Component.translatable(line("stop." + why, random)).append(" ").append(rest));
		return false;
	}
}
