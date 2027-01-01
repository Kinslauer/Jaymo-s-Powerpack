package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.299) Andy (2026-10-28): "the villagers should all either cook or have somewhere to buy food, further influencing
 * the economy." Chef's Delight's cooks and chefs, remade (it needs the real Farmer's Delight, and has no 26.3 build).
 * <p>
 * Twice a day, at lunch and at supper, every one of a settlement's townsfolk (its villagers, children too; not its
 * ruler, who dines at court, nor its folk on duty) has a meal, one of two ways:
 * <ul>
 * <li><b>at home</b>, if there's a stove by their bed (a furnace, smoker, lit campfire, or Kitchen's hot blocks): they
 * take a share of raw food from the storehouse ({@link #HOME_PORTIONS} meals an item), cook it there (smoke, the
 * crackle) and eat;</li>
 * <li><b>bought in town</b> otherwise: at the {@link Buildings#cookhouse cookhouse} or the tavern, else from the stalls
 * by the bell. A meal comes out of the eatery's pot, and the pot from the storehouse: a cook's dish feeds more than raw
 * food ({@link #servings}). Every meal sold pays the realm a share in tax; a {@link Visitors visitor}'s pays it all,
 * money from outside.</li>
 * </ul>
 * The <b>price of a meal</b> follows the larder ({@link #index}): food short for the town's size makes it dear (and
 * the townsfolk grumble and sour), plenty makes it cheap (and they're content). A realm with a full larder sells its
 * surplus to the merchants, and one running short sends its carts out at once to buy food from a trading partner
 * ({@link #trade}, {@link TradeRoutes#arrive}). Nothing to be had
 * at all, and they go without, and a town that keeps going without starves ({@link TownHunger}).
 * <p>
 * Each cookhouse and tavern takes on a <b>cook</b> ({@link Professions#COOK}) from the town's idle villagers. By day
 * the cook works there turning the storehouse's raw food into dishes (bread, baked potatoes, cooked meat, soups and
 * stews, pies), and sells meals to players, and buys their produce while the town is short, at the day's prices.
 */
public final class Meals {
	/** How often meals are thought about (ticks); how far round a seat. */
	static final int EVERY = 20;
	static final double WATCHED = 80.0;
	/** Mealtimes, by the time of day: lunch (Routines' hour) and supper. */
	static final long LUNCH_FROM = 5000L, LUNCH_TO = 7000L, SUPPER_FROM = 10000L, SUPPER_TO = 11800L;
	/** The chance each think that someone who hasn't eaten yet goes for their meal. */
	static final float START_CHANCE = 0.06F;
	/** Their pace; how close is there; the longest they try to get there (ticks); how long a meal takes (ticks). */
	static final float WALK = 0.55F;
	static final double ARRIVE = 2.5;
	static final int TRAVEL_TICKS = 900, MEAL_MIN = 200, MEAL_MORE = 200;
	/**
	 * (Andy's picks r4, r5) Meals with company: the chance a home cook asks a friend or one of the family round, how far the
	 * guest may be, and the chance they ask a player who stands high with them (a hail bubble, answered on the wheel); how
	 * near the player must be to be asked, and to be served.
	 */
	static final float INVITE_CHANCE = 0.2F, PLAYER_INVITE_CHANCE = 0.25F;
	static final double GUEST_RANGE = 48.0, PLAYER_ASK_RANGE = 16.0, PLAYER_SERVE_RANGE = 4.0;
	/** A player is asked round by one who has this many hearts with them, or family. */
	static final int PLAYER_HEARTS = 40;
	/** The chance each think at the table that one of them says something to the other. */
	static final float TABLE_TALK = 0.2F;
	/** A stove counts this near their bed. */
	static final int STOVE_REACH = 6;
	/** Meals a home cook gets out of an item of raw food. */
	static final int HOME_PORTIONS = 2;
	/** Servings in the eatery's pot from an item: a cook's dish, a soup or stew, or anything else. */
	static final int DISH_SERVINGS = 3, STEW_SERVINGS = 4, PLAIN_SERVINGS = 2;
	/** A meal's price in bits ({@link #BITS} to an emerald) when food is as it should be; the realm's tax on townsfolk's meals (percent). (0.7.498) Ten bits to the emerald's worth, as the coinage made it. */
	static final int MEAL_BITS = 2, BITS = 10, TAX_PERCENT = 25;
	/** The food a town wants in store (items): per head, and at least. The price index's bounds (percent). */
	static final int WANT_PER_HEAD = 2, WANT_LEAST = 16, INDEX_LEAST = 50, INDEX_MOST = 300;
	/** Dear from this index (percent; they grumble), cheap below this (they're content); the chance of saying so. */
	static final int DEAR = 175, CHEAP = 75;
	static final float SAY_CHANCE = 0.35F;
	static final int DEAR_MOOD = -1, CHEAP_MOOD = 1, TAVERN_MOOD = 1, WENT_WITHOUT_MOOD = -2;
	/** The food trade (realms, once a day): surplus over this many times the want sold, this many items at most, this many to an emerald. */
	static final int SURPLUS_TIMES = 3, TRADE_MOST = 32, SELL_PER_EMERALD = 8;
	/** The food trade's hour (time of day). */
	static final long TRADE_AT = 1000L;
	/** A cook: their hours (time of day), how near the eatery they're at work, how far they're sought. */
	static final long COOK_FROM = 3000L, COOK_TO = 11800L;
	static final double AT_KITCHEN = 3.5;
	/** A farmer takes on a kitchen only while there are more farmers than this. */
	static final int FARMERS_KEPT = 3;
	/** How often cooks are seen to (ticks). */
	static final int STAFF_EVERY = 200;
	/** A cook's wares: their uses before restocking (each dawn), and the xp a trade gives. */
	static final int WARES_USES = 12, WARES_XP = 2;
	/** Lines each kind of meal has (lang {@code meals.jaymoskingdoms.<kind>.N}). */
	static final int LINES = 4;
	static final double SPEECH_RANGE = 12.0;

	/** Kitchen's hot blocks (a pot or pan over them is a stove), by tag; empty without Kitchen. */
	static final TagKey<net.minecraft.world.level.block.Block> HEAT = TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "heat_sources"));

	/** What a home cook takes for a meal, first to last (then anything edible). */
	private static final List<Item> RAW = List.of(Items.WHEAT, Items.POTATO, Items.CARROT, Items.BEETROOT, Items.BEEF, Items.PORKCHOP, Items.MUTTON,
		Items.CHICKEN, Items.RABBIT, Items.COD, Items.SALMON, Items.APPLE);
	/** What an eatery serves first (its cook's dishes), then anything edible. */
	private static final List<Item> DISHES = List.of(Items.RABBIT_STEW, Items.MUSHROOM_STEW, Items.BEETROOT_SOUP, Items.PUMPKIN_PIE, Items.COOKED_BEEF,
		Items.COOKED_PORKCHOP, Items.COOKED_MUTTON, Items.COOKED_CHICKEN, Items.COOKED_RABBIT, Items.COOKED_COD, Items.COOKED_SALMON, Items.BREAD,
		Items.BAKED_POTATO);
	/** A cook's meat and fish, raw and cooked. */
	private static final Item[][] ROASTS = {
		{Items.BEEF, Items.COOKED_BEEF}, {Items.PORKCHOP, Items.COOKED_PORKCHOP}, {Items.MUTTON, Items.COOKED_MUTTON},
		{Items.CHICKEN, Items.COOKED_CHICKEN}, {Items.RABBIT, Items.COOKED_RABBIT}, {Items.COD, Items.COOKED_COD}, {Items.SALMON, Items.COOKED_SALMON}};
	/** A batch: loaves (three wheat each), potatoes baked, joints roasted; bowls carved from a log. */
	static final int BREAD_BATCH = 4, BAKE_BATCH = 6, ROAST_BATCH = 4, BOWLS_FROM_LOG = 4;

	private enum Way { HOME, EATERY, MARKET }

	private static final class Meal {
		final int faction;
		final Way way;
		final BlockPos to;
		/** The stove (a home cook's) or the counter. */
		final BlockPos at;
		long started;
		long arrived = -1L;
		int length;
		/** (a home cook) How long of it is the cooking (ticks), however long they sit over it after. */
		final int cooking;
		Item dish = Items.BREAD;
		/** (a home cook) What they're cooking it from, in hand till it's done. */
		Item raw = Items.WHEAT;
		/** (a home cook) The town's store they go to first for it, or null once it's in hand (or there's some left at home). */
		@Nullable BlockPos fetch;
		/** The free seat they eat at, looked for once ({@link SeatLife#find}); whether they're sat on it. */
		SeatLife.@Nullable Found seat;
		boolean lookedForSeat, sat;
		boolean served;
		final boolean tavern;
		/** (Needs) a bite between meals: if nothing can be had, it isn't counted as a meal missed. */
		boolean snack;
		/** What's in their hand for it (the raw food at the stove, then the dish), or null. */
		@Nullable Item held;
		/** ((r4) a meal with company) the host, for a guest; the guest, for the host; a player asked round, and whether they've been fed. */
		@Nullable Villager host, guest;
		@Nullable UUID player;
		boolean playerFed;
		/** (a home cook) the table near the stove they carry the dish to, and where they stand at it; looked for once. */
		@Nullable BlockPos table, tableSpot;
		boolean lookedForTable;
		/** (Courses, g5) How long they have to get there (ticks), from the distance. */
		int travel = TRAVEL_TICKS;
		/** (Andy's pick c1) Cooking for the house; or eating what the house's cook made, called to the table when it was ready. */
		boolean houseCook, diner;
		/** (c1) Which mealtime it is ({@code day * 2 + slot}; -1 for a bite between meals). */
		long slotKey = -1L;
		/** (c1) The house cook's board by the stove, and where they stand at it; looked for once. */
		@Nullable BlockPos board, boardSpot;
		boolean lookedForBoard;

		Meal(int faction, Way way, BlockPos to, BlockPos at, long started, int length, boolean tavern) {
			this.faction = faction;
			this.way = way;
			this.to = to;
			this.at = at;
			this.started = started;
			this.length = length;
			this.cooking = length / 2;
			this.tavern = tavern;
		}
	}

	/** An eatery: its building, where meals are handed over, and whether it's the tavern. */
	record Eatery(Works.Built built, BlockPos counter, boolean tavern) {
	}

	private static final Map<UUID, Meal> EATING = new HashMap<>();

	/** (Andy's pick c1) A house's meal: who's cooking it at that stove, for which mealtime, what, and when it went on the table (-1: not yet). */
	private static final class Household {
		final UUID cook;
		final long slotKey;
		Item dish = Items.BREAD;
		long ready = -1L;

		Household(UUID cook, long slotKey) {
			this.cook = cook;
			this.slotKey = slotKey;
		}
	}

	/** (c1) Each house's meal now, by its stove; who cooks in each house (the first who cooked there). */
	private static final Map<Long, Household> HOUSEHOLDS = new HashMap<>();
	private static final Map<Long, UUID> COOK_OF = new HashMap<>();
	/** (c1) How far a house cook calls the household to the table from (blocks); how far a board is looked for from the stove. */
	static final double CALL_REACH = 32.0;
	static final int BOARD_REACH = 4;
	/** (Andy's pick b2) A meal broken off once served, and when: gone back to within {@link Routines#CUT_KEEP}. */
	private record Cut(Meal meal, long at) {
	}

	private static final Map<UUID, Cut> CUT = new HashMap<>();
	/** (Needs) When each last went for a bite between meals, and how long before they try again (ticks). */
	private static final Map<UUID, Long> SNACKED = new HashMap<>();
	static final long SNACK_GAP = 2400L;
	/** Who's had which meal (day * 2 + the meal). */
	private static final Map<UUID, Long> FED = new HashMap<>();
	/** A home cook's portions left of the last item they took, and what it was. */
	private static final Map<UUID, Integer> PANTRY = new HashMap<>();
	private static final Map<UUID, Item> PANTRY_OF = new HashMap<>();
	/** (Andy, 2026-12-21: homes cook between meals too) When each last did (game time). */
	private static final Map<UUID, Long> PASTIME = new HashMap<>();
	/**
	 * Cooking at home to pass the time: the chance each think for someone free with a stove, how long before they do again
	 * (ticks), and the hours of it (time of day), clear of the meals.
	 */
	static final float PASTIME_CHANCE = 0.004F;
	static final long PASTIME_GAP = 9000L, PASTIME_FROM = 1200L, PASTIME_TO = 9400L;
	/** A free seat is looked for this near the table, the counter or the stalls (blocks); sat, they eat at least this long (ticks). */
	static final double SEAT_REACH = 5.0, EATERY_SEAT_REACH = 12.0;
	static final int EAT_SAT = 200;
	/** A stove by their bed, looked for once a day: {day, pos or MISSING}. */
	private static final Map<UUID, long[]> STOVES = new HashMap<>();
	private static final long MISSING = Long.MIN_VALUE;
	/** Per settlement: servings in the eateries' pot, and the dish they are; the till's bits not yet a whole emerald; the food trade's last day. */
	private static final Map<Integer, Integer> POT = new HashMap<>();
	private static final Map<Integer, Item> POT_DISH = new HashMap<>();
	private static final Map<Integer, Integer> TILL = new HashMap<>();
	private static final Map<Integer, Long> TRADED = new HashMap<>();
	/** A cook: the day their wares were last set out. */
	private static final Map<UUID, Long> WARES_DAY = new HashMap<>();
	/** Which of their settlement's eateries each cook keeps. */
	private static final Map<UUID, Integer> COOKS = new HashMap<>();

	private Meals() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Meals::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			EATING.clear();
			CUT.clear();
			SNACKED.clear();
			FED.clear();
			PANTRY.clear();
			PANTRY_OF.clear();
			PASTIME.clear();
			STOVES.clear();
			POT.clear();
			POT_DISH.clear();
			TILL.clear();
			TRADED.clear();
			WARES_DAY.clear();
			COOKS.clear();
			HOUSEHOLDS.clear();
			COOK_OF.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("larder").executes(Meals::larder))));
	}

	/** {@code v} is at a meal just now (going to it, cooking, eating). */
	public static boolean eating(Villager v) {
		return EATING.containsKey(v.getUUID());
	}

	/**
	 * (Andy 2026-12-09, f2) {@code host} has asked {@code player} to their table: true if they're at a meal at home just now
	 * with no player asked yet, and the player is served at the table with them as one asked round is; false otherwise.
	 */
	static boolean seat(Villager host, ServerPlayer player) {
		Meal m = EATING.get(host.getUUID());
		if (m == null || m.way != Way.HOME || m.snack || m.player != null) {
			return false;
		}
		m.player = player.getUUID();
		return true;
	}

	/** It's mealtime at {@code t}, and {@code v} hasn't had theirs: they've somewhere to be (not the realm's own folk, who eat on their own hours). */
	static boolean due(Villager v, long t) {
		int slot = slot(t);
		return slot >= 0 && !(v instanceof Worker w && w.role() >= 0) && !guard(v) && !Rulers.is(v) && !Visitors.is(v)
			&& FED.getOrDefault(v.getUUID(), -1L) != Festivals.day((ServerLevel)v.level()) * 2 + slot;
	}

	private static boolean guard(Villager v) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		return job.equals("guard") || job.equals("archer");
	}

	public static boolean cook(Villager v) {
		return v.getVillagerData().profession().value() == Professions.COOK;
	}

	/** (Andy's pick c2) {@code v} helped in an eatery's kitchen through mealtime {@code slotKey}: they ate there. */
	static void fedInKitchen(Villager v, long slotKey) {
		FED.put(v.getUUID(), slotKey);
		TownHunger.ate(v);
	}

	/** Mealtime just now at {@code t}: 0 lunch, 1 supper, -1 neither. */
	static int slot(long t) {
		return t >= LUNCH_FROM && t < LUNCH_TO ? 0 : t >= SUPPER_FROM && t < SUPPER_TO ? 1 : -1;
	}

	// ---- prices ----------------------------------------------------------------------------------------------------

	/** The food {@code f} wants in store for its size. */
	static int want(Faction f) {
		return Math.max(WANT_LEAST, f.holdings().population() * WANT_PER_HEAD);
	}

	/** The price of food in {@code f} (percent of usual): the want over the stock, within bounds; usual if its larder isn't loaded. */
	static int index(ServerLevel level, Faction f) {
		if (!Storage.loaded(level, f)) {
			return 100;
		}
		int stock = Storage.food(level, f);
		return Math.max(INDEX_LEAST, Math.min(INDEX_MOST, want(f) * 100 / Math.max(1, stock)));
	}

	/** {@code bits} paid to {@code f}'s till; whole emeralds go to its treasury (a realm's: a village keeps no purse). */
	static void pay(MinecraftServer server, Faction f, int bits) {
		if (!f.type().isRealm() || bits <= 0) {
			return;
		}
		int till = TILL.getOrDefault(f.id(), 0) + bits;
		int emeralds = till / BITS;
		TILL.put(f.id(), till % BITS);
		if (emeralds > 0) {
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + emeralds));
		}
	}

	// ---- the day ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		long day = Festivals.day(level);
		int slot = t >= LUNCH_FROM && t < LUNCH_TO ? 0 : t >= SUPPER_FROM && t < SUPPER_TO ? 1 : -1;
		RandomSource random = level.getRandom();
		for (Faction f : Steadings.withAll(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			if (f.type().isRealm() && t >= TRADE_AT && TRADED.getOrDefault(f.id(), -1L) != day) {
				TRADED.put(f.id(), day);
				trade(level, f);
			}
			List<Eatery> eateries = eateries(level, f);
			if (now % STAFF_EVERY == 0) {
				staff(level, f, eateries, day);
			}
			List<Villager> folk = Steadings.folk(level, f, WATCHED);
			for (Villager v : folk) {
				if (cook(v) && !Visitors.is(v)) {
					cookAt(level, f, v, eateries, t, now);
				}
				Meal m = EATING.get(v.getUUID());
				if (m == null && fit(v, t)) {
					// ((b2) a meal broken off once served, gone back to)
					Cut cut = CUT.remove(v.getUUID());
					if (cut != null && now - cut.at() <= Routines.CUT_KEEP && cut.meal().faction == f.id()) {
						m = cut.meal();
						m.arrived = -1L;
						m.started = now;
						m.travel = Courses.travel(v, m.to);
						EATING.put(v.getUUID(), m);
						Courses.fresh(v);
						walk(v, m.to);
					}
				}
				if (m != null) {
					if (m.faction != f.id()) {
						continue;
					}
					boolean broken = m.sat ? SitDownTalks.unfit(v) || !GroundSeats.sitting(v) : !fit(v, t);
					if (broken && m.host == null && m.guest == null) {
						// ((b2) stopped by something: served already, kept to go back to; not yet, it's gone for again while mealtime lasts)
						holdMeal(v, m, null);
						EATING.remove(v.getUUID());
						if (m.served) {
							CUT.put(v.getUUID(), new Cut(m, now));
						} else if (!m.snack) {
							FED.remove(v.getUUID());
						}
						continue;
					}
					if (broken || !step(level, f, v, m, eateries, now)) {
						holdMeal(v, m, null);
						EATING.remove(v.getUUID());
						if (m.host != null) {
							// ((r4) a guest: thanks, and home again; a meal together warms them)
							say(level, v, "guest_leave", random);
							Neighbours.shift(v, m.host, 1);
							GlobalPos home = McaCompat.home(v).orElse(null);
							if (home != null && home.dimension() == level.dimension()) {
								walk(v, home.pos());
							}
						}
					}
					continue;
				}
				if (slot < 0 && t >= PASTIME_FROM && t < PASTIME_TO && random.nextFloat() < PASTIME_CHANCE) {
					pastime(level, f, v, day, t, now);
					continue;
				}
				if (slot < 0 || FED.getOrDefault(v.getUUID(), -1L) == day * 2 + slot || !fit(v, t) || random.nextFloat() >= START_CHANCE) {
					continue;
				}
				if (!Routines.interruptible(v) && !late(t, slot)) {
					// ((b1) an errand under way is finished first; the meal waits, unless mealtime is nearly over)
					continue;
				}
				if (Festivals.going(v)) {
					// (a festival's table feeds them)
					FED.put(v.getUUID(), day * 2 + slot);
					TownHunger.ate(v);
					continue;
				}
				if (waitsForCook(level, f, v, folk, eateries, day, day * 2 + slot, t, now)) {
					// ((c1) someone of the house is cooking, or is about to: they're called to the table when it's ready)
					continue;
				}
				FED.put(v.getUUID(), day * 2 + slot);
				start(level, f, v, eateries, day, day * 2 + slot, now);
				// ((r4) cooking at home: a friend or family asked round, and maybe a player)
				Meal mine = EATING.get(v.getUUID());
				if (mine != null && mine.way == Way.HOME && mine.houseCook && !mine.snack && !v.isBaby()) {
					invite(level, f, v, mine, folk, day * 2 + slot, t, random);
				}
			}
		}
		EATING.entrySet().removeIf(e -> {
			Meal m = e.getValue();
			if (now - m.started <= m.travel + MEAL_MIN + MEAL_MORE + TABLE_WALK + EAT_SAT + 200) {
				return false;
			}
			if (level.getEntity(e.getKey()) instanceof Villager v) {
				holdMeal(v, m, null);
			}
			return true;
		});
		PASTIME.values().removeIf(at -> now - at > PASTIME_GAP);
		long today = Festivals.day(level);
		HOUSEHOLDS.values().removeIf(h -> h.slotKey < today * 2);
		CUT.values().removeIf(c -> now - c.at() > Routines.CUT_KEEP);
	}

	/**
	 * (g2) {@code m}'s stove or counter couldn't be got to: from home to the nearest eatery other than its own, or the stalls by
	 * the bell; from an eatery, the stalls. Null if there's nowhere else.
	 */
	private static @Nullable Meal elsewhere(ServerLevel level, Faction f, Villager v, Meal m, List<Eatery> eateries, long now) {
		RandomSource random = level.getRandom();
		Meal next = null;
		if (m.way != Way.MARKET) {
			Eatery best = null;
			double bestD = Double.MAX_VALUE;
			for (Eatery e : eateries) {
				double d = e.counter().distSqr(v.blockPosition());
				if (!e.counter().closerThan(m.at, 8.0) && d < bestD) {
					bestD = d;
					best = e;
				}
			}
			if (best != null) {
				next = new Meal(f.id(), Way.EATERY, Courses.aim(level, v, best.counter().offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2), 3),
					best.counter(), now, m.length, best.tavern());
			} else if (!f.seat().closerThan(m.at, 8.0)) {
				next = new Meal(f.id(), Way.MARKET, Courses.aim(level, v, f.seat().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 3), f.seat(),
					now, m.length, false);
			}
		}
		if (next != null) {
			next.snack = m.snack;
			next.travel = Courses.travel(v, next.to);
			Courses.fresh(v);
		}
		return next;
	}

	/** (b1) The last tenth of mealtime {@code slot} (0 lunch, 1 supper): an errand gives way to the meal now. */
	private static boolean late(long t, int slot) {
		long from = slot == 0 ? LUNCH_FROM : SUPPER_FROM, to = slot == 0 ? LUNCH_TO : SUPPER_TO;
		return t >= to - (to - from) / 10;
	}

	/** Free for a meal: awake, unafraid, not fighting or talking; a trade or a shift breaks off for it, but not a guard's watch or a ruler's court. */
	private static boolean fit(Villager v, long t) {
		if (!Routines.idle(v) || Rulers.is(v) || McaCompat.following(v) != null || v.hasAttached(Emigrants.MOVE) || Downed.isDowned(v)) {
			return false;
		}
		if (v instanceof Worker w && w.role() >= 0) {
			// (the realm's folk eat from the storehouse on their own hours)
			return false;
		}
		return !guard(v);
	}

	/**
	 * ({@link Needs}) {@code v} is hungry outside mealtimes: a bite, had the way a meal is (cooked at home from the
	 * storehouse, or bought in town). False if they can't just now.
	 */
	static boolean snack(ServerLevel level, Faction f, Villager v) {
		long now = level.getGameTime();
		if (EATING.containsKey(v.getUUID()) || f.type() == FactionType.BARBARIAN || v.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(f.seat())) > WATCHED * WATCHED
			|| now - SNACKED.getOrDefault(v.getUUID(), Long.MIN_VALUE / 2) < SNACK_GAP || !fit(v, Royals.timeOfDay(level))
			|| f.type().isRealm() && Spirits.hungry(level, f)) {
			// (nothing in the storehouse: no use going for a bite)
			return false;
		}
		SNACKED.put(v.getUUID(), now);
		start(level, f, v, eateries(level, f), Festivals.day(level), -1L, now);
		Meal m = EATING.get(v.getUUID());
		if (m != null) {
			m.snack = true;
		}
		return true;
	}

	/**
	 * (Andy, 2026-12-21) {@code v}, free between meals with a stove at home, cooks something there to pass the time, every step
	 * of it as at mealtime, and eats it; only while the town has more food than it wants put by, one cook to a stove.
	 */
	private static void pastime(ServerLevel level, Faction f, Villager v, long day, long t, long now) {
		if (v.isBaby() || cook(v) || PASTIME.containsKey(v.getUUID()) || !Routines.free(v, t) || Routines.busy(v) || !fit(v, t)
			|| f.type() == FactionType.BARBARIAN) {
			return;
		}
		BlockPos stove = stove(level, v, day);
		if (stove == null || !Storage.loaded(level, f) || Storage.food(level, f) <= want(f)
			|| EATING.values().stream().anyMatch(m -> m.way == Way.HOME && m.at.equals(stove))) {
			return;
		}
		PASTIME.put(v.getUUID(), now);
		start(level, f, v, List.of(), day, -1L, now);
		Meal m = EATING.get(v.getUUID());
		if (m != null) {
			m.snack = true;
		}
	}

	/** {@code v} goes for their meal: home to their stove if they've one and food to cook, else to buy one. */
	private static void start(ServerLevel level, Faction f, Villager v, List<Eatery> eateries, long day, long slotKey, long now) {
		RandomSource random = level.getRandom();
		int length = MEAL_MIN + random.nextInt(MEAL_MORE);
		boolean visitor = Visitors.is(v);
		BlockPos stove = visitor ? null : stove(level, v, day);
		Meal m = null;
		boolean left = PANTRY.getOrDefault(v.getUUID(), 0) > 0;
		Household h = stove == null || slotKey < 0 ? null : HOUSEHOLDS.get(stove.asLong());
		boolean ready = h != null && h.slotKey == slotKey && h.ready >= 0;
		if (stove != null && (ready ? pantry(level, f, v) : left || Storage.loaded(level, f) && Storage.food(level, f) > 0)) {
			if (ready) {
				// ((c1) the house's meal is on the table: to the table, to eat it with the rest)
				BlockPos table = table(level, stove);
				m = new Meal(f.id(), Way.HOME, Courses.aim(level, v, table != null ? table : stove, 2), stove, now, length, false);
				m.diner = true;
				m.dish = h.dish;
			} else {
				// ((c1) nobody of the house at it: they cook for them all)
				m = new Meal(f.id(), Way.HOME, Courses.aim(level, v, stove, 2), stove, now, length, false);
				if (slotKey >= 0) {
					m.houseCook = true;
					HOUSEHOLDS.put(stove.asLong(), new Household(v.getUUID(), slotKey));
					COOK_OF.putIfAbsent(stove.asLong(), v.getUUID());
				}
			}
			m.slotKey = slotKey;
			if (!m.diner && !left) {
				// (nothing left at home: to the town's store for it first)
				m.fetch = store(level, f, v);
			}
		} else if (!eateries.isEmpty()) {
			Eatery e = nearest(eateries, v);
			BlockPos seat = Courses.aim(level, v, e.counter().offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2), 3);
			m = new Meal(f.id(), Way.EATERY, seat, e.counter(), now, length, e.tavern());
		} else {
			BlockPos stall = Courses.aim(level, v, f.seat().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 3);
			m = new Meal(f.id(), Way.MARKET, stall, f.seat(), now, length, false);
		}
		BlockPos first = m.fetch != null ? m.fetch : m.to;
		m.travel = Courses.travel(v, first);
		EATING.put(v.getUUID(), m);
		Courses.fresh(v);
		walk(v, first);
	}

	/** The nearest of {@code f}'s stores with food in it, where they stand to take it out; its depot if none can be told. */
	static BlockPos store(ServerLevel level, Faction f, Villager v) {
		BlockPos best = null;
		for (BlockPos p : f.holdings().storage()) {
			if (Loaded.made(level, p) && level.getBlockEntity(p) instanceof net.minecraft.world.Container c && c.hasAnyMatching(Storage::isFood)
				&& (best == null || p.distSqr(v.blockPosition()) < best.distSqr(v.blockPosition()))) {
				best = p;
			}
		}
		return Courses.aim(level, v, best != null ? best : Builders.depot(f), 2);
	}

	/** On the way to the store, or there: {@code m}'s food taken out and in hand. False if there's none to be had, nor a way to it. */
	private static boolean fetch(ServerLevel level, Faction f, Villager v, Meal m, long now) {
		BlockPos at = m.fetch;
		if (!Courses.there(v, at, at, ARRIVE)) {
			if (now - m.started >= m.travel || Courses.noWay(v, at, at, ARRIVE)) {
				return false;
			}
			Courses.keep(v, at, WALK, 1);
			return true;
		}
		if (!pantry(level, f, v)) {
			return false;
		}
		m.fetch = null;
		m.raw = PANTRY_OF.getOrDefault(v.getUUID(), Items.WHEAT);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, at, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
		holdMeal(v, m, m.raw);
		m.started = now;
		m.travel = Courses.travel(v, m.to);
		Courses.fresh(v);
		walk(v, m.to);
		return true;
	}

	/** What {@code raw} is cooked into at a home stove (its own dish, else itself, warmed through). */
	static Item cooked(Item raw) {
		if (raw == Items.WHEAT) {
			return Items.BREAD;
		}
		if (raw == Items.POTATO) {
			return Items.BAKED_POTATO;
		}
		if (raw == Items.BEETROOT) {
			return Items.BEETROOT_SOUP;
		}
		for (Item[] roast : ROASTS) {
			if (roast[0] == raw) {
				return roast[1];
			}
		}
		return raw;
	}

	/**
	 * (Andy's pick c1) {@code v}'s house has someone cooking its meal for this mealtime, or the house's own cook is about to:
	 * they wait to be called to the table ({@link #callHousehold}) rather than cook again. The house's own cook (the first
	 * who cooked there), about, free and not yet fed, is set to it now. False if it's {@code v}'s to cook (or they don't eat
	 * at home).
	 */
	private static boolean waitsForCook(ServerLevel level, Faction f, Villager v, List<Villager> folk, List<Eatery> eateries, long day, long slotKey,
		long t, long now) {
		if (Visitors.is(v)) {
			return false;
		}
		BlockPos stove = stove(level, v, day);
		if (stove == null) {
			return false;
		}
		Household h = HOUSEHOLDS.get(stove.asLong());
		if (h != null && h.slotKey == slotKey) {
			if (h.ready >= 0) {
				return false;
			}
			Meal theirs = EATING.get(h.cook);
			// (the one at it was called away before it was ready: it's someone else's to cook)
			return theirs != null && theirs.houseCook && theirs.at.equals(stove);
		}
		UUID own = COOK_OF.get(stove.asLong());
		if (own == null || own.equals(v.getUUID())) {
			return false;
		}
		for (Villager o : folk) {
			if (o.getUUID().equals(own) && o.isAlive() && !EATING.containsKey(own) && FED.getOrDefault(own, -1L) != slotKey && fit(o, t)
				&& stove.equals(stove(level, o, day))) {
				FED.put(own, slotKey);
				start(level, f, o, eateries, day, slotKey, now);
				return EATING.containsKey(own);
			}
		}
		return false;
	}

	/** (c1) The house's meal is on the table: everyone of it about, free and not yet fed, is called to come and eat. */
	private static void callHousehold(ServerLevel level, Faction f, Villager cook, Meal m, long now) {
		long day = m.slotKey / 2;
		long t = Royals.timeOfDay(level);
		List<Eatery> eateries = eateries(level, f);
		say(level, cook, "ready", level.getRandom());
		for (Villager o : level.getEntitiesOfClass(Villager.class, new AABB(m.at).inflate(CALL_REACH), o -> o != cook && o.isAlive())) {
			if (EATING.containsKey(o.getUUID()) || FED.getOrDefault(o.getUUID(), -1L) == m.slotKey || !fit(o, t) || !m.at.equals(stove(level, o, day))) {
				continue;
			}
			FED.put(o.getUUID(), m.slotKey);
			start(level, f, o, eateries, day, m.slotKey, now);
		}
	}

	/** (c1) Someone else at the same house's table, eating: who {@code v} talks to across it. */
	private static @Nullable Villager tablemate(Villager v, Meal m) {
		for (Villager o : v.level().getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(4.0), o -> o != v && o.isAlive())) {
			Meal om = EATING.get(o.getUUID());
			if (om != null && om.way == Way.HOME && om.at.equals(m.at) && om.arrived >= 0
				&& (om.diner || v.level().getGameTime() - om.arrived >= om.cooking)) {
				return o;
			}
		}
		return null;
	}

	/** (c1) A board by the stove to cut on (a counter, a slab, a barrel top), with room on it; null if none. */
	private static @Nullable BlockPos board(ServerLevel level, BlockPos stove) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(stove.offset(-BOARD_REACH, -1, -BOARD_REACH), stove.offset(BOARD_REACH, 1, BOARD_REACH))) {
			BlockState st = level.getBlockState(p);
			if (!p.equals(stove) && WorkScenes.counterTop(st) && !WorkScenes.isStove(st) && level.getBlockState(p.above()).isAir()) {
				double d = p.distSqr(stove);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	/** Which side of the stove to stand: the one nearer {@code v}. */
	private static net.minecraft.core.Direction direction(ServerLevel level, BlockPos stove, Villager v) {
		Vec3 d = v.position().subtract(Vec3.atCenterOf(stove));
		return net.minecraft.core.Direction.getApproximateNearest(d.x, 0.0, d.z);
	}

	/** One think at a meal; false once it's over. */
	private static boolean step(ServerLevel level, Faction f, Villager v, Meal m, List<Eatery> eateries, long now) {
		RandomSource random = level.getRandom();
		if (m.fetch != null) {
			if (fetch(level, f, v, m, now)) {
				return true;
			}
			// (the store's empty, or can't be got to: bought in town instead; to pass the time, let be)
			Meal next = m.snack ? null : elsewhere(level, f, v, m, eateries, now);
			if (m.houseCook) {
				HOUSEHOLDS.remove(m.at.asLong());
			}
			if (next == null) {
				if (!m.snack) {
					FED.remove(v.getUUID());
				}
				return false;
			}
			next.slotKey = m.slotKey;
			EATING.put(v.getUUID(), next);
			walk(v, next.to);
			return true;
		}
		if (m.arrived < 0) {
			// ((g1) there, or as near as a path gets and in sight of it: Courses)
			boolean there = Courses.there(v, m.to, m.at, ARRIVE);
			if (!there && now - m.started < m.travel) {
				if (!m.served && m.host == null && Courses.noWay(v, m.to, m.at, ARRIVE)) {
					// ((g2) no way to the stove or the counter: a word on it, then the next place to eat)
					Courses.gaveUp(level, v, "place");
					Meal next = elsewhere(level, f, v, m, eateries, now);
					if (next != null) {
						EATING.put(v.getUUID(), next);
						walk(v, next.to);
						return true;
					}
					// (nowhere else: they eat where they've got to)
				} else {
					// ((g4) kept on course)
					Courses.keep(v, m.to, WALK, 1);
					return true;
				}
			}
			// (there, or too long on the way: they eat where they've got to; (b2) a meal gone back to is already theirs)
			m.arrived = now;
			if (m.served) {
				return true;
			}
			if (!serve(level, f, v, m)) {
				say(level, v, "none", random);
				if (!m.snack) {
					McaCompat.cheer(v, WENT_WITHOUT_MOOD);
					TownHunger.wentWithout(level, v);
				}
				return false;
			}
			if (m.diner) {
				// ((c1) what the house's cook made, the same on every plate)
				Household h = HOUSEHOLDS.get(m.at.asLong());
				if (h != null) {
					m.dish = h.dish;
				}
			}
			TownHunger.ate(v);
			FoodVariety.ate(level, v, m.dish, m.way != Way.HOME);
		}
		long in = now - m.arrived;
		boolean cooking = m.way == Way.HOME && !m.diner && in < m.cooking;
		if (m.houseCook && !cooking) {
			Household h = HOUSEHOLDS.get(m.at.asLong());
			if (h != null && h.cook.equals(v.getUUID()) && h.slotKey == m.slotKey && h.ready < 0) {
				// ((c1) plated up: on the table, and the house called to it)
				h.ready = now;
				h.dish = m.dish;
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, m.at, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 0.6F, 1.2F);
				callHousehold(level, f, v, m, now);
			}
		}
		if (cooking && m.host == null && in < m.cooking / 3) {
			// ((c1) first the food cut up on the board by the stove)
			if (!m.lookedForBoard) {
				m.lookedForBoard = true;
				m.board = board(level, m.at);
				m.boardSpot = m.board == null ? null : Construction.standable(level, m.board, 2);
			}
			if (m.board != null && m.boardSpot != null) {
				if (!Courses.there(v, m.boardSpot, m.board, ARRIVE)) {
					Courses.keep(v, m.boardSpot, WALK, 1);
					return true;
				}
				v.getNavigation().stop();
				v.getLookControl().setLookAt(m.board.getX() + 0.5, m.board.getY() + 1.0, m.board.getZ() + 0.5);
				Item raw = m.raw;
				holdMeal(v, m, raw);
				if (random.nextBoolean()) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, m.board, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.4F, 1.3F + random.nextFloat() * 0.3F);
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, raw), m.board.getX() + 0.5, m.board.getY() + 1.1, m.board.getZ() + 0.5,
						4, 0.12, 0.05, 0.12, 0.04);
				}
				return true;
			}
		}
		if (cooking && m.board != null && !Courses.there(v, m.to, m.at, ARRIVE)) {
			// (back from the board to the stove)
			Courses.keep(v, m.to, WALK, 1);
			return true;
		}
		// (Andy's water pick w1: seen eating at home tables) cooked, the dish is carried to the table by the stove, if there's one
		if (m.way == Way.HOME && !cooking) {
			if (!m.lookedForTable) {
				m.lookedForTable = true;
				m.table = table(level, m.at);
				m.tableSpot = m.table == null ? null : Construction.standable(level, m.table, 2);
			}
			// (Andy, 2026-12-21) they eat sitting, if there's a free seat by it: on the way there, the dish in hand
			if (!m.sat && seat(level, f, v, m, in)) {
				return true;
			}
			if (m.seat == null && m.tableSpot != null && v.position().distanceToSqr(Vec3.atBottomCenterOf(m.tableSpot)) > ARRIVE * ARRIVE
				&& in < m.cooking + TABLE_WALK) {
				holdMeal(v, m, m.dish);
				if (Courses.there(v, m.tableSpot, m.table, ARRIVE)) {
					// ((g1) as near the table as a path gets: they eat there)
					m.tableSpot = v.blockPosition();
				} else {
					Courses.keep(v, m.tableSpot, WALK, 1);
				}
				return true;
			}
		}
		if (m.way != Way.HOME && !m.sat && seat(level, f, v, m, in)) {
			// (a seat in the cookhouse or tavern, or about the square)
			return true;
		}
		v.getNavigation().stop();
		BlockPos facing = m.sat ? m.seat.focus() : m.table != null && !cooking ? m.table : m.at;
		v.getLookControl().setLookAt(facing.getX() + 0.5, facing.getY() + 0.5, facing.getZ() + 0.5);
		// (Andy: "i want to be able to SEE the villagers doing their jobs") the food in hand: raw at the stove, then the dish
		holdMeal(v, m, cooking ? m.raw : m.dish);
		if (cooking) {
			if (random.nextBoolean()) {
				level.sendParticles(ParticleTypes.SMOKE, m.at.getX() + 0.5, m.at.getY() + 1.1, m.at.getZ() + 0.5, 2, 0.15, 0.05, 0.15, 0.01);
			}
			// ((c1) a stir, and steam off the pot; (c3) smoke out of the roof over it)
			if (random.nextInt(3) == 0) {
				level.sendParticles(ParticleTypes.CLOUD, m.at.getX() + 0.5, m.at.getY() + 1.2, m.at.getZ() + 0.5, 1, 0.1, 0.05, 0.1, 0.01);
			}
			Chimneys.smoke(level, m.at);
			if (random.nextInt(4) == 0) {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, m.at, random.nextBoolean() ? SoundEvents.CAMPFIRE_CRACKLE : SoundEvents.SMOKER_SMOKE, SoundSource.BLOCKS, 0.5F, 1.0F);
			}
		} else if (company(level, v, m, random)) {
			// ((r4) a word across the table)
		} else if (random.nextInt(3) != 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, m.dish), v.getX(), v.getEyeY() - 0.2, v.getZ(), 5, 0.1, 0.1, 0.1, 0.05);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
		}
		if (in >= m.length) {
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.PLAYER_BURP, SoundSource.NEUTRAL, 0.3F, 1.2F);
			return false;
		}
		return true;
	}

	/**
	 * A free seat to eat at: by the table at home, in the cookhouse or the tavern, about the square from a stall. True while
	 * {@code v} walks to it; sat, or with none to be had, they get on with eating.
	 */
	private static boolean seat(ServerLevel level, Faction f, Villager v, Meal m, long in) {
		long now = level.getGameTime();
		if (!m.lookedForSeat) {
			m.lookedForSeat = true;
			if (m.way == Way.HOME) {
				BlockPos by = m.table != null ? m.table : m.at;
				m.seat = SeatLife.find(level, by, SEAT_REACH, SitDownTalks.by(level, f, by, (int) SEAT_REACH));
			} else {
				m.seat = SeatLife.find(level, v.blockPosition(), EATERY_SEAT_REACH, SitDownTalks.common(level, f));
			}
			if (m.seat != null) {
				// (time to get there, and to eat it sitting)
				m.length = (int) in + TABLE_WALK;
				Courses.fresh(v);
			}
		}
		if (m.seat == null) {
			return false;
		}
		BlockPos pos = m.seat.seat().pos();
		SeatLife.keep(pos, now);
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(pos)) <= SeatLife.AT * SeatLife.AT) {
			v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
			m.sat = SeatLife.sit(v, m.seat);
			m.length = (int) in + EAT_SAT;
		} else if (in < m.length - EVERY && !Courses.noWay(v, pos, pos, SeatLife.AT)) {
			holdMeal(v, m, m.dish);
			Courses.keep(v, pos, WALK, 0);
			return true;
		} else {
			// (couldn't get to it: they eat where they are)
			m.length = (int) in + EAT_SAT / 2;
		}
		if (!m.sat) {
			m.seat = null;
		}
		return false;
	}

	/**
	 * (Andy's picks r4, r5) {@code host}, about to cook at home, asks someone round: a friend they like or one of the family
	 * who hasn't eaten yet walks over, lends a hand at the stove (the cooking's swings and smoke, at the stove's other side),
	 * sits down at the table with them and talks, and goes home after. And now and then a player who stands high with them is
	 * asked too, as a hail bubble answered on the wheel ({@link Menus}); come to the table, they're handed a dish.
	 */
	private static void invite(ServerLevel level, Faction f, Villager host, Meal m, List<Villager> folk, long slotKey, long t, RandomSource random) {
		if (random.nextFloat() < INVITE_CHANCE) {
			Villager best = null;
			int bestRegard = Neighbours.LIKE - 1;
			for (Villager o : folk) {
				if (o == host || o.isBaby() || EATING.containsKey(o.getUUID()) || FED.getOrDefault(o.getUUID(), -1L) == slotKey || !fit(o, t)
					|| o.distanceToSqr(host) > GUEST_RANGE * GUEST_RANGE || Visitors.is(o)) {
					continue;
				}
				int regard = Neighbours.regard(host, o) + (McaCompat.kin(host, o) != McaCompat.STRANGERS ? Neighbours.LIKE : 0);
				if (regard > bestRegard) {
					bestRegard = regard;
					best = o;
				}
			}
			if (best != null) {
				net.minecraft.core.Direction side = direction(level, m.at, host).getOpposite();
				Meal g = new Meal(f.id(), Way.HOME, Construction.standable(level, m.at.relative(side), 2), m.at, level.getGameTime(), m.length, false);
				g.host = host;
				m.guest = best;
				FED.put(best.getUUID(), slotKey);
				EATING.put(best.getUUID(), g);
				walk(best, g.to);
				Speech.say(level, host, Component.translatable("meals.jaymoskingdoms.invite." + random.nextInt(LINES), best.getName()), Speech.WHITE, SPEECH_RANGE);
				say(level, best, "invited", random);
			}
		}
		if (random.nextFloat() >= PLAYER_INVITE_CHANCE) {
			return;
		}
		for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, host.getBoundingBox().inflate(PLAYER_ASK_RANGE),
			p -> !p.isSpectator() && host.hasLineOfSight(p))) {
			if (!ThoughtBubbles.met(player, host) || Hails.foe(host, player)
				|| !(McaCompat.family(host, player) || McaCompat.heartsOf(host, player) >= PLAYER_HEARTS)) {
				continue;
			}
			Menus.ask(player, host, Component.translatable("meals.jaymoskingdoms.ask_player." + random.nextInt(LINES)), List.of(
				Menus.Choice.of(Component.translatable("meals.jaymoskingdoms.ask_player.yes"), p -> {
					m.player = p.getUUID();
					Speech.sayTo(level, host, p, Component.translatable("meals.jaymoskingdoms.player_yes." + random.nextInt(LINES)), Speech.WHITE);
				}),
				Menus.Choice.of(Component.translatable("meals.jaymoskingdoms.ask_player.no"),
					p -> Speech.sayTo(level, host, p, Component.translatable("meals.jaymoskingdoms.player_no." + random.nextInt(LINES)), Speech.WHITE))));
			return;
		}
	}

	/**
	 * At the table with company: now and then a word or a laugh across it, and a player who was asked round and has come is
	 * handed a dish. True if they talked instead of eating this think.
	 */
	private static boolean company(ServerLevel level, Villager v, Meal m, RandomSource random) {
		if (m.player != null && !m.playerFed && level.getPlayerByUUID(m.player) instanceof ServerPlayer player
			&& player.distanceToSqr(v) <= PLAYER_SERVE_RANGE * PLAYER_SERVE_RANGE) {
			m.playerFed = true;
			ItemStack dish = new ItemStack(m.dish == Items.BAKED_POTATO ? Items.BAKED_POTATO : random.nextBoolean() ? Items.COOKED_BEEF : Items.BREAD,
				2);
			player.getInventory().placeItemBackInInventory(dish, net.minecraft.util.Prediction.SERVER_ONLY);
			v.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Speech.sayTo(level, v, player, Component.translatable("meals.jaymoskingdoms.serve_player." + random.nextInt(LINES)), Speech.WHITE);
			McaCompat.cheer(v, 1);
			return true;
		}
		Villager other = m.guest != null ? m.guest : m.host;
		if (other == null && m.way == Way.HOME) {
			// ((c1) the house eating together: a word to whoever else is at the table)
			other = tablemate(v, m);
		}
		if (other == null || !other.isAlive() || other.distanceToSqr(v) > 16.0 || random.nextFloat() >= TABLE_TALK) {
			return false;
		}
		v.getLookControl().setLookAt(other, 30.0F, 30.0F);
		Chats.emote(level, v, random.nextInt(3) == 0 ? Chats.Emote.LAUGH : Chats.Emote.GESTURE);
		if (random.nextInt(3) == 0) {
			say(level, v, "table", random);
		}
		return true;
	}

	/** How long a home cook takes to carry the dish to the table (ticks), and how far from the stove a table is looked for (blocks). */
	static final int TABLE_WALK = 120, TABLE_REACH = 6;

	/**
	 * A table near {@code stove}: one of the furniture's tables (any block named so that isn't a crafting or job table), or a
	 * post with a plate or carpet on it. Null if there's none.
	 */
	static @Nullable BlockPos table(ServerLevel level, BlockPos stove) {
		if (!Loaded.made(level, stove.offset(-TABLE_REACH, 0, -TABLE_REACH), stove.offset(TABLE_REACH, 0, TABLE_REACH))) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(stove.offset(-TABLE_REACH, -1, -TABLE_REACH), stove.offset(TABLE_REACH, 1, TABLE_REACH))) {
			BlockState st = level.getBlockState(p);
			String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
			boolean named = path.endsWith("table") && !path.contains("crafting") && !path.contains("enchanting") && !path.contains("cartography")
				&& !path.contains("fletching") && !path.contains("smithing");
			BlockState top = level.getBlockState(p.above());
			boolean post = st.is(net.minecraft.tags.BlockTags.FENCES) && (top.is(net.minecraft.tags.BlockTags.PRESSURE_PLATES) || top.is(net.minecraft.tags.BlockTags.WOOL_CARPETS));
			if (named || post) {
				double d = p.distSqr(stove);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	/** {@code item} in {@code v}'s hand for the meal (null puts it away): only into an empty hand, only the meal's taken back. */
	private static void holdMeal(Villager v, Meal m, @Nullable Item item) {
		if (item == null && m.sat) {
			// (done, or called away: up from the table)
			m.sat = false;
			m.seat = null;
			m.lookedForSeat = false;
			GroundSeats.standUp(v);
		}
		if (m.held == item) {
			return;
		}
		if (m.held != null && v.getMainHandItem().is(m.held) && WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		m.held = null;
		if (item != null && v.getMainHandItem().isEmpty()) {
			v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			m.held = item;
		}
	}

	/** The meal itself: cooked from the home cook's share, or bought (and paid for). False if there's none to be had. */
	private static boolean serve(ServerLevel level, Faction f, Villager v, Meal m) {
		RandomSource random = level.getRandom();
		if (m.way == Way.HOME) {
			// ((r4) a guest eats from the host's share)
			UUID whose = m.host != null ? m.host.getUUID() : v.getUUID();
			int left = PANTRY.getOrDefault(whose, 0);
			PANTRY.put(whose, Math.max(0, left - 1));
			// (what they've really got to cook, and what it makes)
			m.raw = PANTRY_OF.getOrDefault(whose, Items.WHEAT);
			m.dish = cooked(m.raw);
			if (random.nextFloat() < SAY_CHANCE) {
				say(level, v, v.isBaby() ? "home_child" : "home", random);
			}
			return true;
		}
		Item dish = takeServing(level, f);
		if (dish == null) {
			return false;
		}
		m.dish = dish;
		m.served = true;
		int index = index(level, f);
		int price = Math.max(1, MEAL_BITS * index / 100);
		boolean visitor = Visitors.is(v);
		pay(level.getServer(), f, visitor ? price : Math.max(1, price * TAX_PERCENT / 100));
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.5F, 1.0F);
		if (visitor) {
			if (random.nextFloat() < SAY_CHANCE) {
				say(level, v, "visitor", random);
			}
			return true;
		}
		if (index >= DEAR) {
			McaCompat.cheer(v, DEAR_MOOD);
			if (random.nextFloat() < SAY_CHANCE) {
				say(level, v, "dear", random);
			}
		} else if (index <= CHEAP) {
			McaCompat.cheer(v, CHEAP_MOOD);
			if (random.nextFloat() < SAY_CHANCE) {
				say(level, v, "cheap", random);
			}
		} else if (random.nextFloat() < SAY_CHANCE) {
			say(level, v, m.tavern ? "tavern" : m.way == Way.EATERY ? "eatery" : "market", random);
		}
		if (m.tavern) {
			// (good company over a meal)
			McaCompat.cheer(v, TAVERN_MOOD);
		}
		return true;
	}

	/** A serving from {@code f}'s pot, filled from the storehouse (its cook's dishes first); the dish, or null if there's no food. */
	private static @Nullable Item takeServing(ServerLevel level, Faction f) {
		int pot = POT.getOrDefault(f.id(), 0);
		if (pot <= 0) {
			if (!Storage.loaded(level, f)) {
				return null;
			}
			Item lastDish = POT_DISH.get(f.id());
			ItemStack food = ItemStack.EMPTY;
			// Prefer a dish different from the previous pot so well-stocked cookhouses serve varied meals
			for (Item dish : DISHES) {
				if (dish == lastDish) {
					continue;
				}
				food = Storage.take(level, f, dish, 1);
				if (!food.isEmpty()) {
					break;
				}
			}
			if (food.isEmpty()) {
				food = Storage.take(level, f, stack -> Storage.isFood(stack) && stack.getItem() != lastDish, 1);
			}
			if (food.isEmpty() && lastDish != null) {
				food = Storage.take(level, f, lastDish, 1);
			}
			if (food.isEmpty()) {
				food = Storage.take(level, f, Storage::isFood, 1);
			}
			if (food.isEmpty()) {
				return null;
			}
			Item item = food.getItem();
			if (item == Items.MUSHROOM_STEW || item == Items.RABBIT_STEW || item == Items.BEETROOT_SOUP) {
				// (the bowl goes back on the shelf)
				Storage.put(level, f, Items.BOWL, 1);
			}
			pot = servings(item);
			POT_DISH.put(f.id(), item);
		}
		POT.put(f.id(), pot - 1);
		return POT_DISH.getOrDefault(f.id(), Items.BREAD);
	}

	/** The servings an item makes in the pot. */
	static int servings(Item item) {
		if (item == Items.MUSHROOM_STEW || item == Items.RABBIT_STEW || item == Items.BEETROOT_SOUP || item == Items.PUMPKIN_PIE) {
			return STEW_SERVINGS;
		}
		return DISHES.contains(item) ? DISH_SERVINGS : PLAIN_SERVINGS;
	}

	/** A home cook has a share to cook: what's left of the last, else an item of raw food from the storehouse. */
	private static boolean pantry(ServerLevel level, Faction f, Villager v) {
		if (PANTRY.getOrDefault(v.getUUID(), 0) > 0) {
			return true;
		}
		if (!Storage.loaded(level, f)) {
			return false;
		}
		ItemStack got = ItemStack.EMPTY;
		for (Item raw : RAW) {
			got = Storage.take(level, f, raw, 1);
			if (!got.isEmpty()) {
				break;
			}
		}
		if (got.isEmpty()) {
			got = Storage.take(level, f, Storage::isFood, 1);
		}
		if (got.isEmpty()) {
			return false;
		}
		PANTRY.put(v.getUUID(), HOME_PORTIONS);
		PANTRY_OF.put(v.getUUID(), got.getItem());
		return true;
	}

	/**
	 * A stove by {@code v}'s bed (looked for once a day), or null: a furnace, smoker, lit campfire, one of Kitchen's hot
	 * blocks, or a Hearthstead cooking pot, bread oven or fireplace ({@link Hearthstead#STOVES}).
	 */
	static @Nullable BlockPos stove(ServerLevel level, Villager v, long day) {
		long[] known = STOVES.get(v.getUUID());
		if (known != null && known[0] == day) {
			return known[1] == MISSING ? null : BlockPos.of(known[1]);
		}
		BlockPos found = null;
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home != null && home.dimension() == level.dimension()) {
			BlockPos lo = home.pos().offset(-STOVE_REACH, -2, -STOVE_REACH), hi = home.pos().offset(STOVE_REACH, 2, STOVE_REACH);
			if (!Loaded.made(level, home.pos()) || !Loaded.made(level, lo, hi)) {
				return null; // (the land round the home isn't made yet: look again next time, don't keep "no stove" for the day)
			}
			double best = Double.MAX_VALUE;
			for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
				BlockState state = level.getBlockState(p);
				boolean hot = state.is(Blocks.FURNACE) || state.is(Blocks.SMOKER) || state.is(HEAT) || state.is(Hearthstead.STOVES)
					|| state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT);
				double d = p.distSqr(home.pos());
				if (hot && d < best) {
					best = d;
					found = p.immutable();
				}
			}
		}
		STOVES.put(v.getUUID(), new long[] {day, found == null ? MISSING : found.asLong()});
		return found;
	}

	// ---- eateries and cooks --------------------------------------------------------------------------------------

	/** The middle of {@code f}'s first standing tavern at its floor, or null without one (school bouts are held there of an evening). */
	public static @org.jspecify.annotations.Nullable BlockPos tavern(ServerLevel level, Faction f) {
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0 && b.entry().equals(Planner.TAVERN)) {
				return new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2);
			}
		}
		return null;
	}

	/** {@code f}'s standing cookhouses and taverns. */
	static List<Eatery> eateries(ServerLevel level, Faction f) {
		List<Eatery> out = new ArrayList<>();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			boolean tavern = b.entry().equals(Planner.TAVERN);
			if (b.ruined() != 0 || !tavern && !b.entry().equals("cookhouse") && !b.entry().equals(Blossom.NOODLE_STALL)) {
				continue;
			}
			out.add(new Eatery(b, counter(level, b), tavern));
		}
		return out;
	}

	/** Where an eatery's meals are handed over: its smoker (the kitchen), else its middle. */
	private static BlockPos counter(ServerLevel level, Works.Built b) {
		BlockPos top = b.top();
		if (com.jaymoskingdoms.Loaded.made(level, b.min()) && com.jaymoskingdoms.Loaded.made(level, top)) {
			for (BlockPos p : BlockPos.betweenClosed(b.min(), new BlockPos(top.getX(), Math.min(top.getY(), b.min().getY() + 3), top.getZ()))) {
				// (a noodle stall's kitchen is its wok)
				if (level.getBlockState(p).is(Blocks.SMOKER) || WorkScenes.isWok(level.getBlockState(p))) {
					return p.immutable();
				}
			}
		}
		return new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2);
	}

	private static Eatery nearest(List<Eatery> eateries, Villager v) {
		Eatery best = eateries.get(0);
		for (Eatery e : eateries) {
			if (e.counter().distSqr(v.blockPosition()) < best.counter().distSqr(v.blockPosition())) {
				best = e;
			}
		}
		return best;
	}

	/** Each eatery has a cook: an idle townsperson takes it on if it hasn't (and every cook's wares are set out each day). */
	private static void staff(ServerLevel level, Faction f, List<Eatery> eateries, long day) {
		List<Villager> about = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !Visitors.is(v));
		int cooks = 0;
		long farmers = about.stream().filter(v -> !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.FARMER)).count();
		for (Villager v : about) {
			if (cook(v)) {
				COOKS.put(v.getUUID(), cooks);
				cooks++;
				if (WARES_DAY.getOrDefault(v.getUUID(), -1L) != day) {
					WARES_DAY.put(v.getUUID(), day);
					wares(level, f, v);
				}
			}
		}
		if (cooks >= eateries.size()) {
			return;
		}
		for (Villager v : about) {
			// (with nobody idle, a nitwit, or a farmer out of plenty: taverns stood without a cook)
			if (!v.isBaby() && (v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT)
				|| v.getVillagerData().profession().is(VillagerProfession.FARMER) && farmers > FARMERS_KEPT) && !(v instanceof Worker w && w.role() >= 0) && !Rulers.is(v)
				&& (f.leader().isEmpty() || !f.leader().get().equals(v.getUUID())) && !McaCompat.playerFamily(v) && McaCompat.following(v) == null
				&& !v.hasAttached(Emigrants.MOVE)) {
				v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(Professions.COOK)));
				// (a little experience, so the game doesn't take the trade off them for want of a job site)
				v.setVillagerXp(Math.max(1, v.getVillagerXp()));
				v.setPersistenceRequired();
				WARES_DAY.put(v.getUUID(), day);
				wares(level, f, v);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 2.1, v.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
				say(level, v, "hired", level.getRandom());
				return;
			}
		}
	}

	/** By day, a cook keeps to the nearest eatery and turns raw food in the storehouse into dishes there. */
	private static void cookAt(ServerLevel level, Faction f, Villager v, List<Eatery> eateries, long t, long now) {
		if (eateries.isEmpty() || t < COOK_FROM || t >= COOK_TO || v.isSleeping() || EATING.containsKey(v.getUUID()) || !Routines.idle(v)
			|| v.getTradingPlayer() != null) {
			return;
		}
		// (each eatery has its own cook, not all of them in the nearest kitchen)
		Eatery e = eateries.get(Math.floorMod(COOKS.getOrDefault(v.getUUID(), 0), eateries.size()));
		Vec3 at = Vec3.atCenterOf(e.counter());
		// (at the counter and the stove beside it, their work seen through WorkScenes, a step or two further)
		double reach = WorkScenes.working(v) ? AT_KITCHEN + 2.0 : AT_KITCHEN;
		if (v.distanceToSqr(at) > reach * reach) {
			if (v.getNavigation().isDone()) {
				// (to a cook's spot by the stove, where the eatery marks one: Spots)
				BlockPos spot = kitchenSpot(level, f, v, e);
				walk(v, spot != null ? spot : Construction.standable(level, e.counter(), 2));
			}
			return;
		}
		// cutting, cooking and setting out the dishes, where a player is near enough to see it, and only what's really being
		// made of the storehouse's food (TownWork)
		if (!TownWork.cooking(level, v, e.counter()) || !WorkScenes.cook(level, v, e.counter(), v.getVillagerData().profession(), now)) {
			// ((Andy's pick c2) nothing to cook just now: the kitchen wiped down and set straight, never stood idle)
			v.getLookControl().setLookAt(at.x, at.y, at.z);
			if (level.getRandom().nextInt(4) == 0) {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, e.counter(), SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 0.3F, 1.4F);
			}
		}
	}

	/** A free cook's spot marked in eatery {@code e}, near enough its counter to work there, now held for {@code v}; else null. */
	private static @Nullable BlockPos kitchenSpot(ServerLevel level, Faction f, Villager v, Eatery e) {
		List<Spots.Placed> marked = Spots.marked(level, f, e.built());
		if (marked == null) {
			return null;
		}
		List<Spots.Placed> near = new ArrayList<>();
		for (Spots.Placed s : marked) {
			if (s.pos().closerToCenterThan(Vec3.atCenterOf(e.counter()), AT_KITCHEN - 0.5)) {
				near.add(s);
			}
		}
		Spots.Placed spot = Spots.take(level, v.getUUID(), v.blockPosition(), near, "cook"::equals);
		return spot == null ? null : spot.pos();
	}

	/** A cook's batch of dishes from the storehouse's raw food, starting from a different dish each time (true if they made any). */
	static boolean batch(ServerLevel level, Faction f, RandomSource random) {
		// (Wok & Bowl) Mohknee's, the Blossom land's and the harbour towns' cooks work the wok as often as the plain menu
		if (random.nextInt(WokKitchens.WOK_ONE_IN) == 0 && WokKitchens.menu(level, f) && WokKitchens.batch(level, f, random)) {
			return true;
		}
		int first = random.nextInt(5);
		for (int i = 0; i < 5; i++) {
			if (dish(level, f, (first + i) % 5)) {
				return true;
			}
		}
		return false;
	}

	private static boolean dish(ServerLevel level, Faction f, int which) {
		switch (which) {
			case 0 -> {
				Item flour = KitchenCompat.item("flour");
				if (flour != null) {
					// ((Andy's mill picks b1, b2) bread is from flour now: three flour and water make two dough, two loaves; and
					// where the town has a baker, the bread is theirs to bake: Bakers)
					if (Bakers.baking(level, f)) {
						return false;
					}
					int batches = Math.min(BREAD_BATCH / 2, Storage.count(level, f, flour) / 3);
					if (batches <= 0) {
						return false;
					}
					Storage.take(level, f, flour, batches * 3);
					Storage.put(level, f, Items.BREAD, batches * 2);
					TownWork.note(flour, Items.BREAD);
					return true;
				}
				// (without Kitchen there's no flour: wheat straight to bread, as ever)
				int loaves = Math.min(BREAD_BATCH, Storage.count(level, f, Items.WHEAT) / 3);
				if (loaves <= 0) {
					return false;
				}
				Storage.take(level, f, Items.WHEAT, loaves * 3);
				Storage.put(level, f, Items.BREAD, loaves);
				TownWork.note(Items.WHEAT, Items.BREAD);
				return true;
			}
			case 1 -> {
				return convert(level, f, Items.POTATO, Items.BAKED_POTATO, BAKE_BATCH);
			}
			case 2 -> {
				for (Item[] roast : ROASTS) {
					if (Storage.count(level, f, roast[0]) > 0) {
						return convert(level, f, roast[0], roast[1], ROAST_BATCH);
					}
				}
				return false;
			}
			case 3 -> {
				if (!bowl(level, f)) {
					return false;
				}
				if (Storage.count(level, f, Items.BEETROOT) >= 6) {
					Storage.take(level, f, Items.BEETROOT, 6);
					Storage.take(level, f, Items.BOWL, 1);
					Storage.put(level, f, Items.BEETROOT_SOUP, 1);
					TownWork.note(Items.BEETROOT, Items.BEETROOT_SOUP);
					return true;
				}
				if (Storage.count(level, f, Items.RED_MUSHROOM) > 0 && Storage.count(level, f, Items.BROWN_MUSHROOM) > 0) {
					Storage.take(level, f, Items.RED_MUSHROOM, 1);
					Storage.take(level, f, Items.BROWN_MUSHROOM, 1);
					Storage.take(level, f, Items.BOWL, 1);
					Storage.put(level, f, Items.MUSHROOM_STEW, 1);
					TownWork.note(Items.BROWN_MUSHROOM, Items.MUSHROOM_STEW);
					return true;
				}
				return false;
			}
			default -> {
				if (Storage.count(level, f, Items.PUMPKIN) > 0 && Storage.count(level, f, Items.SUGAR) > 0 && Storage.count(level, f, Items.EGG) > 0) {
					Storage.take(level, f, Items.PUMPKIN, 1);
					Storage.take(level, f, Items.SUGAR, 1);
					Storage.take(level, f, Items.EGG, 1);
					Storage.put(level, f, Items.PUMPKIN_PIE, 1);
					TownWork.note(Items.PUMPKIN, Items.PUMPKIN_PIE);
					return true;
				}
				return false;
			}
		}
	}

	/** A bowl in the storehouse, carving some from one of its logs if there's none. */
	static boolean bowl(ServerLevel level, Faction f) {
		if (Storage.count(level, f, Items.BOWL) > 0) {
			return true;
		}
		Item log = Production.logItem(level, f);
		if (Storage.take(level, f, log, 1).isEmpty()) {
			return false;
		}
		Storage.put(level, f, Items.BOWL, BOWLS_FROM_LOG);
		return true;
	}

	private static boolean convert(ServerLevel level, Faction f, Item from, Item to, int most) {
		ItemStack taken = Storage.take(level, f, from, most);
		if (taken.isEmpty()) {
			return false;
		}
		TownWork.note(from, to);
		int left = Storage.put(level, f, to, taken.getCount());
		if (left > 0) {
			Storage.put(level, f, from, left);
		}
		return left < taken.getCount();
	}

	/**
	 * A cook's wares at today's prices: meals for an emerald (more when food is cheap), and while the town is short, the
	 * town's want of players' produce (wheat, potatoes, carrots, meat) for an emerald, fewer the shorter it is.
	 */
	static void wares(ServerLevel level, Faction f, Villager v) {
		int index = index(level, f);
		MerchantOffers offers = new MerchantOffers();
		int loaves = Math.max(1, Math.min(12, 600 / index));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.BREAD, loaves), WARES_USES, WARES_XP, 0.05F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.BAKED_POTATO, Math.max(1, Math.min(16, 800 / index))), WARES_USES,
			WARES_XP, 0.05F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.COOKED_BEEF, Math.max(1, Math.min(8, 400 / index))), WARES_USES,
			WARES_XP, 0.05F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, Math.max(1, index / 100)), new ItemStack(Items.MUSHROOM_STEW), WARES_USES, WARES_XP, 0.05F));
		if (WokKitchens.menu(level, f)) {
			WokKitchens.wares(offers, index);
		}
		if (index > 100) {
			int crops = Math.max(4, Math.min(24, 2000 / index));
			offers.add(new MerchantOffer(new ItemCost(Items.WHEAT, crops), new ItemStack(Items.EMERALD), WARES_USES, WARES_XP, 0.05F));
			offers.add(new MerchantOffer(new ItemCost(Items.POTATO, crops), new ItemStack(Items.EMERALD), WARES_USES, WARES_XP, 0.05F));
			offers.add(new MerchantOffer(new ItemCost(Items.CARROT, crops), new ItemStack(Items.EMERALD), WARES_USES, WARES_XP, 0.05F));
			offers.add(new MerchantOffer(new ItemCost(Items.BEEF, Math.max(2, crops / 2)), new ItemStack(Items.EMERALD), WARES_USES, WARES_XP, 0.05F));
		}
		v.setOffers(offers);
	}

	/** A trade with one of the cooks: produce sold to them goes into the town's storehouse, and the meals they sell come out of it. */
	public static void traded(Villager v, MerchantOffer offer) {
		if (!cook(v) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), WATCHED);
		if (f == null || f.fallen() || !Storage.loaded(level, f)) {
			return;
		}
		ItemStack paid = offer.getCostA();
		if (Storage.isFood(paid)) {
			Storage.put(level, f, paid.copy());
		}
		ItemStack sold = offer.getResult();
		if (Storage.isFood(sold)) {
			Storage.take(level, f, sold.getItem(), sold.getCount());
		}
	}

	// ---- the food trade --------------------------------------------------------------------------------------------

	/**
	 * Once a day: a realm with a full larder sells its surplus to the merchants (into its treasury), and one running short
	 * buys bread in out of its treasury, as much as it can afford.
	 */
	static void trade(ServerLevel level, Faction f) {
		if (!Storage.loaded(level, f)) {
			return;
		}
		MinecraftServer server = level.getServer();
		int stock = Storage.food(level, f);
		int want = want(f);
		if (stock > want * SURPLUS_TIMES) {
			int sell = Math.min(TRADE_MOST, stock - want * 2);
			int sold = 0;
			for (int i = 0; i < sell; i++) {
				// (what keeps least well goes first: the raw food)
				ItemStack s = ItemStack.EMPTY;
				for (Item raw : RAW) {
					s = Storage.take(level, f, raw, 1);
					if (!s.isEmpty()) {
						break;
					}
				}
				if (s.isEmpty()) {
					s = Storage.take(level, f, Storage::isFood, 1);
				}
				if (s.isEmpty()) {
					break;
				}
				sold++;
			}
			int emeralds = sold / SELL_PER_EMERALD;
			if (emeralds > 0) {
				Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + emeralds));
			}
			JaymosKingdoms.LOGGER.debug("{} sold {} food for {} emeralds", f.name(), sold, emeralds);
		} else if (stock < want / 2 && f.treasury() > 0
			&& Caravans.ledger(server).caravans().values().stream().noneMatch(c -> c.home() == f.id() && !c.smuggle())) {
			// (Andy, 2026-11-19: no food out of nowhere) it sends its carts out now to buy food from a trading partner, paid for out of
			// its treasury when they get there (TradeRoutes#arrive): it comes in on the road, or not at all if the partner has none
			// to spare or the carts are robbed
			TradeRoutes.start(level, f, true);
		}
	}

	// ---- odds and ends -----------------------------------------------------------------------------------------------

	private static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
	}

	private static void say(ServerLevel level, Villager v, String kind, RandomSource random) {
		Speech.say(level, v, Component.translatable("meals.jaymoskingdoms." + kind + "." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}

	/** {@code /kingdom larder}: the settlement round you: its food in store and wanted, the price of a meal, its eateries and cooks, today's visitors. */
	private static int larder(CommandContext<CommandSourceStack> c) {
		MinecraftServer server = c.getSource().getServer();
		ServerLevel level = Factions.level(server);
		Faction f = Factions.around(server, c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()), 160.0);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.larder_none"));
			return 0;
		}
		boolean loaded = Storage.loaded(level, f);
		int stock = loaded ? Storage.food(level, f) : -1;
		int cooks = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE), v -> v.isAlive() && cook(v)).size();
		int visitors = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED), v -> v.isAlive() && Visitors.is(v)).size();
		Component food = loaded ? Component.literal(Integer.toString(stock)) : Component.translatable("message.jaymoskingdoms.larder_unseen");
		c.getSource().sendSuccess(() -> Component.translatable("message.jaymoskingdoms.larder", f.name(), food, want(f), index(level, f),
			eateries(level, f).size(), cooks, visitors), false);
		return 1;
	}
}
