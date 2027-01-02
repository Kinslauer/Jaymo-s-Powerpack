package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

/**
 * House commissions (Andy's picks, 2026-12-10): a player pays a town's builders to put up a house for them, at a spot of
 * their own choosing. The town's steward (the Property menu's "Have a house built") or its foreman, hailed at work, takes
 * the order: one of the town's own houses, a pattern book's for its land, or the player's own mason's-table design
 * (castles and keeps stay the mason's table's). They choose whether to bring the materials to a crate by the stakes or
 * buy them from the town's stores, and get a commission plan ({@link HousePlan}) to set where it goes: within
 * {@link #NEAR} blocks of the storehouse it costs nothing more; up to {@link #FAR} blocks it costs a walking fee, and the
 * crew camps at the site ({@link HouseSites}). Half the fee is paid when the plan is set, half at hand-over, when the
 * foreman hands over the key (the doors are locked till then); a house not paid for in {@link #WAIT_DAYS} days is the
 * town's. The crew build it as they build their own ({@link Construction}), ahead of the town's growth but behind a
 * rebuilding. A house they built can have a wing added and can be mended for pay; a revering town's gift house goes
 * through the same steps, free.
 */
public final class HouseOrders {
	// ===== the knobs ================================================================================================
	/** Within this far of the storehouse a site costs nothing more; past it, up to {@link #FAR}, a walking fee a block. */
	static final int NEAR = Construction.WORK_RADIUS, FAR = 500;
	/** The builders' fee a block laid (milli) in a poor town; a prosperous and a wealthy town charge more. */
	static final long PER_BLOCK = 150L;
	static final double PROSPEROUS_TIMES = 1.3, WEALTHY_TIMES = 1.6;
	/** What friends pay of the fee: friendly, honoured, revered. */
	static final double FRIENDLY_SHARE = 0.85, HONOURED_SHARE = 0.6, REVERED_SHARE = 0.5;
	/** The walking fee (milli) a block past {@link #NEAR}. */
	static final long TRAVEL_PER_BLOCK = 100L;
	/** Taking down what's up, a share of the fee a block. */
	static final double TEARDOWN_SHARE = 0.25;
	/** The least reputation a town's builders take an order at ("likes you at least a little"). */
	static final int LIKED = 1;
	/** Orders under way: one a town, three in all. */
	static final int PER_TOWN = 1, IN_ALL = 3;
	/** Days a finished house waits for the second half before it's the town's. */
	static final int WAIT_DAYS = 7;
	/** Choices on a page of the menus. */
	static final int PAGE = 5;
	/** How near (blocks) a builder must be to the owner to tell them news of their house. */
	static final double NEWS_REACH = 16.0;
	/** Groundwork and taking down: a step this often (ticks). */
	static final int STEP_TICKS = 8;
	/** The kinds of building the pattern books have that a crew may put up for a player (castles never). */
	static final List<String> KINDS = List.of("house", "farmhouse", "firewatch_tower", "barn", "windmill", "chapel", "stable", "smithy", "tavern",
		"fishery", "mason", "butcher");
	// ================================================================================================================

	/**
	 * An order's kind: a new house, a wing added to one they built, a house mended, or a guild tavern of theirs grown to its
	 * next tier round itself ({@link GuildTaverns}, Andy's Taverns &amp; Adventurers pick g1).
	 */
	static final int NEW = 0, WING = 1, MEND = 2, GROW = 3;
	/** Where an order stands. */
	static final int PLANNED = 0, BUILDING = 1, GROUNDWORK = 2, AWAITING = 3, HANDED = 4, TEARDOWN = 5, LOST = 6;
	/** News to tell the owner when they're next near a builder (bits). */
	static final int STAKED = 1, SHORT = 2, DONE = 4, FORFEIT = 8, MENDED = 16, CALLED_OFF = 32, NO_CELLAR = 64, MINED = 128, GROWN = 256;
	/** The guild's taverns a player can order new (the bigger ones are grown into from these). */
	static final int GUILD_NEW_TIERS = 2;

	/** One order (kept on the Overworld, {@link #ORDERS}). */
	static final class Order {
		String id = "";
		int faction;
		UUID owner = new UUID(0L, 0L);
		String ownerName = "";
		String entry = "house";
		long variant;
		int kind = NEW;
		boolean gift, buy;
		/** For a wing or a mending: the order of the house it's for. */
		String parent = "";
		int stage = PLANNED;
		BlockPos origin = BlockPos.ZERO, min = BlockPos.ZERO, max = BlockPos.ZERO;
		int rotation, height;
		/** The crate by the stakes (null till they're in). */
		@Nullable BlockPos crate;
		/** The crew's camp (tents' blocks and fire), and its beds' heads. */
		List<BlockPos> camp = new ArrayList<>(), beds = new ArrayList<>();
		BlockPos fire = BlockPos.ZERO;
		boolean far;
		/** Milli: the builders' whole fee, what's been paid of it, the walking fee, what the bought materials cost, and the worth carted to the crate so far. */
		long fee, paid, travel, goods, delivered;
		int blocks;
		boolean laid;
		/** A guild tavern's owner has picked its house once (the next time costs them: {@link GuildHouses#fly}). */
		boolean picked;
		/** The day it was finished (for the wait), the key its doors answer. */
		long done, key;
		int news;
		String shortOf = "";
		/** How far through the groundwork or the taking down. */
		int step;
		/** Milli: the digging in the fee (a planned house's cellar and mine, {@link HousePlanner#labour}). */
		long labour;
		/** The groundwork is done (the cellar's digging next, if it has one); how far through the cellar. */
		boolean grounded;
		int cellarStep;
		/**
		 * The miners' mine ({@link HouseMines}): how far on ({@code mineStage}), the top of its shaft (in the cellar's
		 * floor), the way its ladder faces, the lowest open cell of the shaft, the chamber's floor, the chests in it,
		 * what's been dug before the chests were in (item id, count) and the ore they've still to follow.
		 */
		int mineStage;
		BlockPos mineTop = BlockPos.ZERO;
		int mineFacing, mineY, mineFloor;
		List<BlockPos> chests = new ArrayList<>(), vein = new ArrayList<>();
		Map<String, Integer> haul = new HashMap<>();

		Rotation rotation() {
			return Rotation.values()[Math.floorMod(this.rotation, 4)];
		}

		boolean active() {
			return this.stage != HANDED && this.stage != LOST;
		}

		CompoundTag save() {
			CompoundTag t = new CompoundTag();
			t.putString("id", this.id);
			t.putInt("faction", this.faction);
			t.store("owner", UUIDUtil.CODEC, this.owner);
			t.putString("owner_name", this.ownerName);
			t.putString("entry", this.entry);
			t.putLong("variant", this.variant);
			t.putInt("kind", this.kind);
			t.putBoolean("gift", this.gift);
			t.putBoolean("buy", this.buy);
			t.putString("parent", this.parent);
			t.putInt("stage", this.stage);
			t.putLong("origin", this.origin.asLong());
			t.putLong("min", this.min.asLong());
			t.putLong("max", this.max.asLong());
			t.putInt("rotation", this.rotation);
			t.putInt("height", this.height);
			if (this.crate != null) {
				t.putLong("crate", this.crate.asLong());
			}
			t.store("camp", Codec.LONG.listOf(), this.camp.stream().map(BlockPos::asLong).toList());
			t.store("beds", Codec.LONG.listOf(), this.beds.stream().map(BlockPos::asLong).toList());
			t.putLong("fire", this.fire.asLong());
			t.putBoolean("far", this.far);
			t.putLong("fee", this.fee);
			t.putLong("paid", this.paid);
			t.putLong("travel", this.travel);
			t.putLong("goods", this.goods);
			t.putLong("delivered", this.delivered);
			t.putInt("blocks", this.blocks);
			t.putBoolean("laid", this.laid);
			t.putBoolean("picked", this.picked);
			t.putLong("done", this.done);
			t.putLong("key", this.key);
			t.putInt("news", this.news);
			t.putString("short_of", this.shortOf);
			t.putInt("step", this.step);
			t.putLong("labour", this.labour);
			t.putBoolean("grounded", this.grounded);
			t.putInt("cellar_step", this.cellarStep);
			t.putInt("mine_stage", this.mineStage);
			t.putLong("mine_top", this.mineTop.asLong());
			t.putInt("mine_facing", this.mineFacing);
			t.putInt("mine_y", this.mineY);
			t.putInt("mine_floor", this.mineFloor);
			t.store("chests", Codec.LONG.listOf(), this.chests.stream().map(BlockPos::asLong).toList());
			t.store("vein", Codec.LONG.listOf(), this.vein.stream().map(BlockPos::asLong).toList());
			t.store("haul", Codec.unboundedMap(Codec.STRING, Codec.INT), this.haul);
			return t;
		}

		static Order load(CompoundTag t) {
			Order o = new Order();
			o.id = t.getStringOr("id", "");
			o.faction = t.getIntOr("faction", 0);
			o.owner = t.read("owner", UUIDUtil.CODEC).orElse(new UUID(0L, 0L));
			o.ownerName = t.getStringOr("owner_name", "");
			o.entry = t.getStringOr("entry", "house");
			o.variant = t.getLongOr("variant", 0L);
			o.kind = t.getIntOr("kind", NEW);
			o.gift = t.getBooleanOr("gift", false);
			o.buy = t.getBooleanOr("buy", false);
			o.parent = t.getStringOr("parent", "");
			o.stage = t.getIntOr("stage", PLANNED);
			o.origin = BlockPos.of(t.getLongOr("origin", 0L));
			o.min = BlockPos.of(t.getLongOr("min", 0L));
			o.max = BlockPos.of(t.getLongOr("max", 0L));
			o.rotation = t.getIntOr("rotation", 0);
			o.height = t.getIntOr("height", 0);
			o.crate = t.contains("crate") ? BlockPos.of(t.getLongOr("crate", 0L)) : null;
			o.camp = new ArrayList<>(t.read("camp", Codec.LONG.listOf()).orElse(List.of()).stream().map(BlockPos::of).toList());
			o.beds = new ArrayList<>(t.read("beds", Codec.LONG.listOf()).orElse(List.of()).stream().map(BlockPos::of).toList());
			o.fire = BlockPos.of(t.getLongOr("fire", 0L));
			o.far = t.getBooleanOr("far", false);
			o.fee = t.getLongOr("fee", 0L);
			o.paid = t.getLongOr("paid", 0L);
			o.travel = t.getLongOr("travel", 0L);
			o.goods = t.getLongOr("goods", 0L);
			o.delivered = t.getLongOr("delivered", 0L);
			o.blocks = t.getIntOr("blocks", 0);
			o.laid = t.getBooleanOr("laid", false);
			o.picked = t.getBooleanOr("picked", false);
			o.done = t.getLongOr("done", 0L);
			o.key = t.getLongOr("key", 0L);
			o.news = t.getIntOr("news", 0);
			o.shortOf = t.getStringOr("short_of", "");
			o.step = t.getIntOr("step", 0);
			o.labour = t.getLongOr("labour", 0L);
			o.grounded = t.getBooleanOr("grounded", false);
			o.cellarStep = t.getIntOr("cellar_step", 0);
			o.mineStage = t.getIntOr("mine_stage", 0);
			o.mineTop = BlockPos.of(t.getLongOr("mine_top", 0L));
			o.mineFacing = t.getIntOr("mine_facing", 0);
			o.mineY = t.getIntOr("mine_y", 0);
			o.mineFloor = t.getIntOr("mine_floor", 0);
			o.chests = new ArrayList<>(t.read("chests", Codec.LONG.listOf()).orElse(List.of()).stream().map(BlockPos::of).toList());
			o.vein = new ArrayList<>(t.read("vein", Codec.LONG.listOf()).orElse(List.of()).stream().map(BlockPos::of).toList());
			o.haul = new HashMap<>(t.read("haul", Codec.unboundedMap(Codec.STRING, Codec.INT)).orElse(Map.of()));
			return o;
		}
	}

	/** Every order, and the next order's number. Kept on the Overworld. */
	static final AttachmentType<CompoundTag> ORDERS = AttachmentRegistry.create(JaymosKingdoms.id("house_orders"),
		builder -> builder.persistent(CompoundTag.CODEC));

	private static final Map<String, Order> CACHE = new LinkedHashMap<>();
	private static @Nullable MinecraftServer cachedFor;
	private static long next;

	private HouseOrders() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HouseOrders::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CACHE.clear();
			cachedFor = null;
			HouseSites.clear();
			HousePlan.clear();
		});
	}

	// ---- the book ---------------------------------------------------------------------------------------------------

	static Map<String, Order> all(MinecraftServer server) {
		if (cachedFor != server) {
			CACHE.clear();
			cachedFor = server;
			CompoundTag root = Factions.level(server).getAttachedOrElse(ORDERS, new CompoundTag());
			next = root.getLongOr("next", 1L);
			for (CompoundTag t : root.read("orders", CompoundTag.CODEC.listOf()).orElse(List.of())) {
				Order o = Order.load(t);
				if (!o.id.isEmpty()) {
					CACHE.put(o.id, o);
				}
			}
		}
		return CACHE;
	}

	static void save(MinecraftServer server) {
		all(server);
		CompoundTag root = new CompoundTag();
		root.putLong("next", next);
		root.store("orders", CompoundTag.CODEC.listOf(), CACHE.values().stream().map(Order::save).toList());
		Factions.level(server).setAttached(ORDERS, root);
	}

	static @Nullable Order get(MinecraftServer server, String id) {
		return all(server).get(id);
	}

	private static void drop(MinecraftServer server, Order o) {
		all(server).remove(o.id);
		save(server);
	}

	/** The order {@code p} (a project of {@code faction}'s) is being built for, or null if it's the town's own. */
	static @Nullable Order of(MinecraftServer server, int faction, Works.Project p) {
		for (Order o : all(server).values()) {
			if (o.faction == faction && o.stage == BUILDING && o.entry.equals(p.entry()) && o.origin.equals(p.origin())) {
				return o;
			}
		}
		return null;
	}

	/** {@code p} is a player's commission, not the town's own work. */
	static boolean isOrder(MinecraftServer server, int faction, Works.Project p) {
		return of(server, faction, p) != null;
	}

	/** The project building {@code o}, if it's under way. */
	static Works.@Nullable Project project(MinecraftServer server, Order o) {
		for (Works.Project p : Works.of(server, o.faction).projects()) {
			if (p.entry().equals(o.entry) && p.origin().equals(o.origin)) {
				return p;
			}
		}
		return null;
	}

	/** The town's own projects (its commissions left out), for what it plans and needs. */
	static List<Works.Project> own(MinecraftServer server, int faction, List<Works.Project> projects) {
		List<Works.Project> out = new ArrayList<>();
		for (Works.Project p : projects) {
			if (!isOrder(server, faction, p)) {
				out.add(p);
			}
		}
		return out;
	}

	/**
	 * Which of the faction's projects its crew works on: with no commission among them, as before (each builder his own
	 * share, {@code fallback}); else a rebuilding first, then a commission whose crate isn't empty, then the town's own,
	 * then a commission waiting on its materials.
	 */
	static Works.Project pick(ServerLevel level, Faction f, List<Works.Project> projects, Works.Project fallback) {
		MinecraftServer server = level.getServer();
		List<Works.Project> orders = new ArrayList<>(), town = new ArrayList<>();
		for (Works.Project p : projects) {
			(isOrder(server, f.id(), p) ? orders : town).add(p);
		}
		if (orders.isEmpty()) {
			return fallback;
		}
		for (Works.Project p : town) {
			if (p.ruins() && Rebuilds.rebuilding(server, f, p)) {
				return p;
			}
		}
		long now = level.getGameTime();
		for (Works.Project p : orders) {
			Order o = of(server, f.id(), p);
			if (o != null && !HouseSites.waiting(o, now)) {
				return p;
			}
		}
		return town.isEmpty() ? orders.getFirst() : town.getFirst();
	}

	/** Every house ordered, under way or handed over (not the town's to build over): {minX, minZ, maxX, maxZ}. */
	static List<int[]> boxes(MinecraftServer server) {
		List<int[]> out = new ArrayList<>();
		for (Order o : all(server).values()) {
			if (o.stage != PLANNED && o.stage != LOST) {
				out.add(new int[] {o.min.getX(), o.min.getZ(), o.max.getX(), o.max.getZ()});
			}
		}
		return out;
	}

	/** Some order still uses design {@code id} (so it may not be changed under it). */
	static boolean usesDesign(MinecraftServer server, String id) {
		for (Order o : all(server).values()) {
			if (o.entry.equals(id) && o.active()) {
				return true;
			}
		}
		return false;
	}

	private static List<Order> ordersOf(MinecraftServer server, UUID player) {
		List<Order> out = new ArrayList<>();
		for (Order o : all(server).values()) {
			if (o.owner.equals(player)) {
				out.add(o);
			}
		}
		return out;
	}

	// ---- prices -----------------------------------------------------------------------------------------------------

	/** The builders' fee a block for {@code player} in {@code f}: dearer in a richer town, less for friends. */
	static long perBlock(MinecraftServer server, Faction f, ServerPlayer player) {
		double rich = switch (Wealth.of(server, f)) {
			case POOR -> 1.0;
			case PROSPEROUS -> PROSPEROUS_TIMES;
			case WEALTHY -> WEALTHY_TIMES;
		};
		int rep = Reputation.get(player, f.id());
		double friend = rep >= 800 ? REVERED_SHARE : rep >= 400 ? HONOURED_SHARE : rep >= 100 ? FRIENDLY_SHARE : 1.0;
		return Math.max(1L, Math.round(PER_BLOCK * rich * friend));
	}

	/** The walking fee for a site {@code distance} blocks from the storehouse. */
	static long travel(int distance) {
		return Math.max(0L, (long)(distance - NEAR) * TRAVEL_PER_BLOCK);
	}

	/** What the materials for {@code eighths} (raw item to eighths) cost from the town's stores. */
	static long goods(MinecraftServer server, Map<Item, Integer> eighths) {
		long sum = 0L;
		for (var e : Materials.whole(eighths).entrySet()) {
			sum += Economy.worth(server, e.getKey()) * e.getValue();
		}
		return sum;
	}

	/** Paid in: the town's treasury gets it (whole coins). */
	private static void toTown(MinecraftServer server, Faction f, long milli) {
		long coins = milli / Money.UNIT;
		if (coins != 0L) {
			Factions.update(server, f.id(), x -> x.withTreasury(Math.max(0L, x.treasury() + coins)));
		}
	}

	/**
	 * Paid back to {@code o}'s owner out of the town's treasury: into their purse if they're on, else into their account
	 * at the bank ({@link CityBank#credit}), as a landlord's rent is paid while they're away.
	 */
	static void refund(MinecraftServer server, @Nullable Faction f, Order o, long milli) {
		if (milli <= 0L) {
			return;
		}
		ServerPlayer owner = server.getPlayerList().getPlayer(o.owner);
		if (owner != null) {
			Money.pay(owner, f, milli);
		} else {
			CityBank.credit(server, o.owner, milli);
		}
		if (f != null) {
			toTown(server, f, -milli);
		}
	}

	// ---- who takes orders -------------------------------------------------------------------------------------------

	/** A town whose builders take orders: standing, lawful, with a catalogue and a crew. */
	static boolean builds(Faction f) {
		return !f.fallen() && f.type() != FactionType.BARBARIAN && !Blueprint.catalogue(f.type()).isEmpty() && Builders.crewCount(f) > 0;
	}

	/** Why {@code f}'s builders won't take an order from {@code player} now (a key's last part), or null. */
	static @Nullable String refusal(MinecraftServer server, ServerPlayer player, Faction f, boolean gift) {
		if (!builds(f)) {
			return "no_crew";
		}
		if (!Economy.atPeace(server, f)) {
			return "war";
		}
		if (!gift && Reputation.get(player, f.id()) < LIKED) {
			return "unliked";
		}
		int here = 0, everywhere = 0;
		for (Order o : ordersOf(server, player.getUUID())) {
			if (o.active()) {
				everywhere++;
				if (o.faction == f.id()) {
					here++;
				}
			}
		}
		if (!gift && here >= PER_TOWN) {
			return "one_here";
		}
		if (everywhere >= IN_ALL) {
			return "three";
		}
		return null;
	}

	/** The town {@code who} is the foreman of, at work: its builders take orders. */
	private static @Nullable Faction foremanTown(LivingEntity who) {
		if (!(who instanceof Worker w) || w.role() != Folk.FOREMAN || !(who.level() instanceof ServerLevel level) || who.isSleeping()) {
			return null;
		}
		Faction f = Factions.get(level.getServer(), w.factionId());
		return f != null && builds(f) ? f : null;
	}

	/** {@code player} can ask {@code who} about a house: a town's foreman ({@link Hails.Act#HOUSE_ORDER}). */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		return foremanTown(who) != null;
	}

	/** {@code player} hailed a town's foreman about a house: the menu. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		Faction f = foremanTown(mob);
		if (f != null) {
			menu(level, player, mob, f);
		}
	}

	// ---- the menus --------------------------------------------------------------------------------------------------

	private static Component t(String key, Object... args) {
		return Component.translatable("house_orders.jaymoskingdoms." + key, args);
	}

	private static void say(ServerLevel level, LivingEntity speaker, ServerPlayer player, String key, Object... args) {
		Speech.sayTo(level, speaker, player, t(key, args), Speech.WHITE);
	}

	/** The builders' menu (from the steward's Property menu or the foreman): a house, the promised house, your orders. */
	static void menu(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f) {
		MinecraftServer server = level.getServer();
		String why = refusal(server, player, f, false);
		boolean promised = GiftHouses.promised(server, player.getUUID(), f.id());
		long mine = ordersOf(server, player.getUUID()).stream().filter(o -> o.faction == f.id()).count();
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(t("menu.new"), why == null, p -> designs(level, p, speaker, f, new Ask(NEW, "", false), 0)));
		if (promised) {
			choices.add(Menus.Choice.of(t("menu.gift"), refusal(server, player, f, true) == null, p -> designs(level, p, speaker, f, new Ask(NEW, "", true), 0)));
		}
		choices.add(Menus.Choice.of(t("menu.mine", mine), mine > 0L, p -> mine(level, p, speaker, f, 0)));
		// (2026-12-18) a siege engine put up, a coin a part (SiegeBuilders)
		choices.add(SiegeBuilders.choice(level, player, speaker, f));
		Component words = why == null ? t("words." + level.getRandom().nextInt(3), f.name()) : t("why." + why, f.name());
		Menus.ask(player, speaker, words, choices);
	}

	/** {@link GiftHouses}: the town's promised house, taken up: its designs, the town paying. */
	static void promisedHouse(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f) {
		if (refusal(level.getServer(), player, f, true) != null) {
			menu(level, player, speaker, f);
			return;
		}
		designs(level, player, speaker, f, new Ask(NEW, "", true), 0);
	}

	/** What's being asked for: a new house (or the promised one), or a wing on house {@code parent}. */
	record Ask(int kind, String parent, boolean gift) {
	}

	/** One building a crew can put up for a player: its entry and variant, and what it's called on the menu. */
	record Design(String entry, long variant, Component name) {
	}

	/** Everything {@code f}'s builders can put up for {@code player}: the town's own houses, its land's pattern books, the player's designs. */
	static List<Design> designs(ServerLevel level, ServerPlayer player, Faction f) {
		MinecraftServer server = level.getServer();
		List<Design> out = new ArrayList<>();
		if (Planner.entry(f, GiftHouses.HOUSE) != null) {
			for (int i = 0; i < 3; i++) {
				out.add(new Design(GiftHouses.HOUSE, townVariant(level, f, player, i), t("design.town", i + 1)));
			}
		}
		for (String kind : KINDS) {
			if (Planner.entry(f, kind) == null) {
				continue;
			}
			List<Library.Book> books = Library.choices(level, f, kind);
			for (int i = 0; i < books.size(); i++) {
				Library.Book b = books.get(i);
				if (!b.castle() && Library.crew(server, b, kind) != null) {
					out.add(new Design(kind, Library.MARK | (long)i << 13, t("design.book", b.name(), BuildNews.name(kind))));
				}
			}
		}
		if (Planner.entry(f, RingersBell.ID) != null) {
			out.add(new Design(RingersBell.ID, 0L, BuildNews.name(RingersBell.ID)));
		}
		// (the adventurers' guild's own taverns, the small ones: a player's tavern grows from there, tier by tier)
		if (Planner.entry(f, Planner.TAVERN) != null && GuildTaverns.takes(level, f)) {
			for (int tier = 1; tier <= GUILD_NEW_TIERS; tier++) {
				out.add(new Design(Planner.TAVERN, GuildTaverns.variant(tier), t("design.guild", tier)));
			}
		}
		String me = player.getGameProfile().name();
		for (String name : Designs.names(server)) {
			if (Designs.author(server, name).equalsIgnoreCase(me) && Designs.entry(Designs.PREFIX + name) != null) {
				out.add(new Design(Designs.PREFIX + name, 0L, t("design.own", name)));
			}
		}
		return out;
	}

	/** The town's own house {@code i} for {@code player}: a variant of its "house" (never a pattern book's or another mod's). */
	private static long townVariant(ServerLevel level, Faction f, ServerPlayer player, int i) {
		long v = level.getSeed() * 0x9E3779B97F4A7C15L + f.id() * 0xC2B2AE3D27D4EB4FL + player.getUUID().getLeastSignificantBits() * 0x165667B19E3779F9L
			+ (i + 1) * 0x27D4EB2F165667C5L;
		v ^= v >>> 31;
		v *= 0xBF58476D1CE4E5B9L;
		v ^= v >>> 29;
		v &= ~CtovHalls.MARK_BITS;
		return v == 0L ? 1L : v;
	}

	/** The blueprint for {@code entry} as {@code f} would draw it, or null. */
	static @Nullable Blueprint blueprint(ServerLevel level, Faction f, String entry, long variant) {
		Blueprint.Entry e = Planner.entry(f, entry);
		return e == null ? null : e.maker().make(level, f, variant);
	}

	/** The most buildings one hire screen lists. */
	static final int MAX_DESIGNS = 40;

	/**
	 * What {@code f}'s builders can put up for {@code player}: on the hire screen ({@link HouseView}), with each one's size,
	 * price and a model; a client without it gets them listed in talk, a page at a time.
	 */
	private static void designs(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, Ask ask, int page) {
		if (HouseView.canShow(player)) {
			HouseView.open(level, player, speaker, f, ask);
			return;
		}
		List<Design> all = designs(level, player, f);
		int first = Math.max(0, Math.min(page, Math.max(0, (all.size() - 1) / PAGE))) * PAGE;
		List<Menus.Choice> choices = new ArrayList<>();
		for (Design d : all.subList(Math.min(first, all.size()), Math.min(all.size(), first + PAGE))) {
			Blueprint bp = blueprint(level, f, d.entry(), d.variant());
			if (bp == null) {
				continue;
			}
			Component label = SaidLines.as(t("design.sized", d.name(), bp.width(), bp.depth(), bp.height()), t("design.i_say", d.name()));
			choices.add(Menus.Choice.of(label, p -> terms(level, p, speaker, f, ask, d)));
		}
		if (first + PAGE < all.size()) {
			int nextPage = first / PAGE + 1;
			choices.add(Menus.Choice.of(t("more"), p -> designs(level, p, speaker, f, ask, nextPage)));
		}
		choices.add(Menus.Choice.of(t("back"), p -> menu(level, p, speaker, f)));
		Menus.ask(player, speaker, t(all.isEmpty() ? "which.none" : ask.kind() == WING ? "which.wing" : "which." + level.getRandom().nextInt(2)), choices);
	}

	/** The blocks of {@code bp} that cost materials (what the fee is reckoned on), and the raw materials (eighths). */
	static int costed(ServerLevel level, Faction f, Blueprint bp, Map<Item, Integer> eighths) {
		int n = 0;
		for (Blueprint.Placement pl : bp.blocks()) {
			Materials.Cost c = Materials.cost(level, f, pl.state());
			if (c != null) {
				n++;
				eighths.merge(c.item(), c.eighths(), Integer::sum);
			}
		}
		return n;
	}

	/** The price, and how the materials come: brought to the crate, or bought from the stores. */
	private static void terms(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, Ask ask, Design d) {
		MinecraftServer server = level.getServer();
		Blueprint bp = blueprint(level, f, d.entry(), d.variant());
		if (bp == null) {
			menu(level, player, speaker, f);
			return;
		}
		if (ask.gift()) {
			order(level, player, speaker, f, ask, d, true);
			return;
		}
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int blocks = costed(level, f, bp, eighths);
		long fee = (blocks + HousePlanner.labour(d.entry())) * perBlock(server, f, player);
		long goods = goods(server, eighths);
		Map<Item, Integer> whole = Materials.whole(eighths);
		int wood = 0, stone = 0;
		for (var e : whole.entrySet()) {
			if (e.getKey() == Items.COBBLESTONE) {
				stone += e.getValue();
			} else {
				wood += e.getValue();
			}
		}
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(t("terms.bring", wood, stone), p -> order(level, p, speaker, f, ask, d, false)));
		choices.add(Menus.Choice.of(t("terms.buy", Money.text(f, goods)), p -> order(level, p, speaker, f, ask, d, true)));
		choices.add(Menus.Choice.of(t("back"), p -> designs(level, p, speaker, f, ask, 0)));
		Menus.ask(player, speaker, t("terms.words", blocks, Money.text(f, fee), NEAR, Money.text(f, TRAVEL_PER_BLOCK)), choices);
	}

	/** The order is taken: the plan to set it with, in hand. */
	static void order(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, Ask ask, Design d, boolean buy) {
		MinecraftServer server = level.getServer();
		if (refusal(server, player, f, ask.gift()) != null) {
			menu(level, player, speaker, f);
			return;
		}
		Order o = new Order();
		all(server);
		o.id = Long.toString(next++);
		o.faction = f.id();
		o.owner = player.getUUID();
		o.ownerName = player.getGameProfile().name();
		o.entry = d.entry();
		o.variant = d.variant();
		o.kind = ask.kind();
		o.parent = ask.parent();
		o.gift = ask.gift();
		o.buy = buy || ask.gift();
		o.stage = PLANNED;
		long key = level.getRandom().nextLong();
		o.key = key == 0L ? 1L : key;
		if (ask.kind() == WING) {
			Order parent = get(server, ask.parent());
			if (parent != null) {
				o.key = parent.key;
			}
		}
		all(server).put(o.id, o);
		save(server);
		if (ask.gift()) {
			GiftHouses.asked(server, player.getUUID(), f.id());
		}
		give(player, HousePlan.stack(o, f));
		level.playSound(null, speaker.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		say(level, speaker, player, ask.kind() == WING ? "ordered.wing" : "ordered." + level.getRandom().nextInt(2), NEAR);
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** {@code player}'s orders with {@code f}, a page at a time. */
	private static void mine(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, int page) {
		MinecraftServer server = level.getServer();
		List<Order> all = ordersOf(server, player.getUUID()).stream().filter(o -> o.faction == f.id()).toList();
		int first = Math.max(0, Math.min(page, Math.max(0, (all.size() - 1) / PAGE))) * PAGE;
		List<Menus.Choice> choices = new ArrayList<>();
		for (Order o : all.subList(Math.min(first, all.size()), Math.min(all.size(), first + PAGE))) {
			String id = o.id;
			Component label = SaidLines.as(t("mine_item", t("kind." + o.kind), o.stage == PLANNED ? t("unset") : Component.literal(o.min.getX() + ", " + o.min.getZ()),
				status(level, o)), t("mine_item.i_say"));
			choices.add(Menus.Choice.of(label, p -> one(level, p, speaker, f, id)));
		}
		if (first + PAGE < all.size()) {
			int nextPage = first / PAGE + 1;
			choices.add(Menus.Choice.of(t("more"), p -> mine(level, p, speaker, f, nextPage)));
		}
		choices.add(Menus.Choice.of(t("back"), p -> menu(level, p, speaker, f)));
		Menus.ask(player, speaker, t("which_order"), choices);
	}

	/** How far along {@code o} is, in a word or two. */
	static Component status(ServerLevel level, Order o) {
		return switch (o.stage) {
			case PLANNED -> t("status.planned");
			case BUILDING -> t("status.building", progress(level, o));
			case GROUNDWORK -> t("status.groundwork");
			case AWAITING -> o.gift ? t("status.ready") : t("status.awaiting", Math.max(0L, o.done + WAIT_DAYS - Deeds.today(level.getServer())));
			case TEARDOWN -> t("status.teardown");
			case LOST -> t("status.lost");
			default -> t("status.handed");
		};
	}

	/** Percent done: the ground readied is the first tenth, the building the rest. */
	static int progress(ServerLevel level, Order o) {
		MinecraftServer server = level.getServer();
		Works.Project p = project(server, o);
		Faction f = Factions.get(server, o.faction);
		if (p == null || f == null) {
			return 0;
		}
		Planner.Layout l = Construction.layout(level, f, p);
		if (l == null || p.stage() == Works.STAKE) {
			return 0;
		}
		if (p.stage() == Works.PREP) {
			return Math.min(10, p.index() * 10 / Math.max(1, l.columns()));
		}
		return Math.min(99, 10 + p.index() * 90 / Math.max(1, l.ops().size()));
	}

	/** One of {@code player}'s orders: what can be done with it now. */
	private static void one(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id) {
		MinecraftServer server = level.getServer();
		Order o = get(server, id);
		if (o == null || !o.owner.equals(player.getUUID())) {
			mine(level, player, speaker, f, 0);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		Component words;
		switch (o.stage) {
			case PLANNED -> {
				choices.add(Menus.Choice.of(t("one.new_plan"), p -> {
					give(p, HousePlan.stack(o, f));
					one(level, p, speaker, f, id);
				}));
				choices.add(Menus.Choice.of(t("one.call_off"), p -> callOff(level, p, speaker, f, id, false)));
				words = t("one.planned");
			}
			case BUILDING -> {
				if (!o.laid) {
					choices.add(Menus.Choice.of(t("one.call_off_all"), p -> callOff(level, p, speaker, f, id, false)));
				} else {
					choices.add(Menus.Choice.of(t("one.call_off_half"), p -> callOff(level, p, speaker, f, id, false)));
					long down = teardownFee(level, player, f, o);
					choices.add(Menus.Choice.of(t("one.take_down", Money.text(f, down)), Money.canPay(player, f, down), p -> callOff(level, p, speaker, f, id, true)));
				}
				words = o.stage == BUILDING && !o.shortOf.isEmpty() && HouseSites.waiting(o, level.getGameTime())
					? t("one.short", progress(level, o), Component.translatable(Materials.item(o.shortOf).getDescriptionId()))
					: t("one.building", progress(level, o));
			}
			case GROUNDWORK -> words = t("one.groundwork");
			case AWAITING -> {
				long due = o.fee - o.paid;
				choices.add(Menus.Choice.of(due <= 0L ? t("one.keys") : t("one.pay", Money.text(f, due)), due <= 0L || Money.canPay(player, f, due),
					p -> handOver(level, p, speaker, f, id)));
				words = o.gift ? t("one.ready") : t("one.awaiting", Math.max(0L, o.done + WAIT_DAYS - Deeds.today(server)));
			}
			case TEARDOWN -> words = t("one.teardown");
			// (gone to the town unpaid: no wing or mending, it isn't theirs)
			case LOST -> words = t("one.lost", WAIT_DAYS);
			default -> {
				if (o.kind == NEW) {
					choices.add(Menus.Choice.of(t("one.wing"), refusal(server, player, f, false) == null,
						p -> designs(level, p, speaker, f, new Ask(WING, id, false), 0)));
					int missing = missing(level, f, o);
					long mend = (long)missing * perBlock(server, f, player);
					choices.add(Menus.Choice.of(t("one.mend", missing, Money.text(f, mend)), missing > 0 && refusal(server, player, f, false) == null
						&& Money.canPay(player, f, mend), p -> mendTerms(level, p, speaker, f, id)));
					if (guild(o)) {
						choices.add(Menus.Choice.of(t("one.house", GuildTaverns.houseOf(level, f, o.variant).title()), p -> houses(level, p, speaker, f, id)));
					}
					if (guild(o) && GuildTaverns.tierOf(o.variant) < GuildTaverns.TIERS) {
						choices.add(Menus.Choice.of(t("one.grow", GuildTaverns.tierOf(o.variant) + 1), refusal(server, player, f, false) == null,
							p -> growTerms(level, p, speaker, f, id)));
					}
				}
				words = t(o.kind == WING ? "one.handed_wing" : "one.handed");
			}
		}
		choices.add(Menus.Choice.of(t("back"), p -> mine(level, p, speaker, f, 0)));
		Menus.ask(player, speaker, words, choices);
	}

	/** Which of the guild's three houses {@code player}'s tavern flies for: the first pick is free, a change costs standing. */
	private static void houses(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id) {
		Order o = get(level.getServer(), id);
		if (o == null || !o.owner.equals(player.getUUID()) || o.stage != HANDED || !guild(o)) {
			mine(level, player, speaker, f, 0);
			return;
		}
		GuildHouses.House now = GuildTaverns.houseOf(level, f, o.variant);
		List<Menus.Choice> choices = new ArrayList<>();
		for (GuildHouses.House h : GuildHouses.House.values()) {
			choices.add(Menus.Choice.of(t("house." + (h == now ? "keep" : "pick"), h.title(), GuildHouses.word(GuildHouses.step(player, h))), h != now || !o.picked, p -> {
				Order still = get(level.getServer(), id);
				if (still != o || !o.owner.equals(p.getUUID()) || o.stage != HANDED) {
					return;
				}
				GuildHouses.fly(level, p, f, o, h);
				say(level, speaker, p, "house.done." + h.key);
			}));
		}
		choices.add(Menus.Choice.of(t("back"), p -> one(level, p, speaker, f, id)));
		Menus.ask(player, speaker, o.picked ? t("house.change", now.title()) : t("house.first", now.title()), choices);
	}

	// ---- setting the plan -------------------------------------------------------------------------------------------

	/**
	 * {@code player} set the plan for {@code o} at {@code spot} ({@link HousePlan}): the first half of the fee, the walking
	 * fee and any materials bought are paid, and the project is the crew's. False (and nothing's changed) if they can't pay.
	 */
	static boolean place(ServerLevel level, ServerPlayer player, Order o, HousePlan.Spot spot) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, o.faction);
		if (f == null || o.stage != PLANNED) {
			return false;
		}
		String why = refusal(server, player, f, o.gift);
		// (this order itself counts among the player's own)
		if (why != null && !why.equals("one_here") && !why.equals("three")) {
			player.sendOverlayMessage(t("why." + why, f.name()));
			return false;
		}
		Blueprint bp = blueprint(level, f, o.entry, o.variant);
		if (bp == null) {
			return false;
		}
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int blocks = costed(level, f, bp, eighths);
		if (spot.fill() > 0) {
			eighths.merge(Items.COBBLESTONE, spot.fill() * Materials.WHOLE, Integer::sum);
		}
		long labour = o.gift ? 0L : HousePlanner.labour(o.entry) * perBlock(server, f, player);
		long fee = o.gift ? 0L : blocks * perBlock(server, f, player) + labour;
		long walk = o.gift ? 0L : travel(spot.distance());
		long goods = o.buy && !o.gift ? goods(server, eighths) : 0L;
		long due = fee / 2L + walk + goods;
		if (due > 0L && !Money.charge(player, f, due)) {
			player.sendOverlayMessage(t("plan.poor", Money.text(f, due)));
			return false;
		}
		toTown(server, f, due);
		o.fee = fee;
		o.labour = labour;
		o.paid = fee / 2L;
		o.travel = walk;
		o.goods = goods;
		o.blocks = blocks;
		o.origin = spot.origin();
		o.rotation = spot.rotation().ordinal();
		o.min = spot.origin();
		o.max = spot.origin().offset(spot.w() - 1, Math.max(0, bp.height() - 1), spot.d() - 1);
		o.height = bp.height();
		o.far = spot.distance() > NEAR;
		o.stage = BUILDING;
		start(server, f, o, Works.STAKE);
		level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.8F, 1.0F);
		player.sendOverlayMessage(t("plan.set", f.name()));
		return true;
	}

	/** The crew's project for {@code o}, begun at {@code stage}. */
	private static void start(MinecraftServer server, Faction f, Order o, int stage) {
		Works.Project project = new Works.Project(o.entry, o.origin, o.rotation(), stage, 0, Map.of(), List.of(), -1, Factions.level(server).getGameTime(),
			false, o.variant);
		Works.update(server, f.id(), s -> {
			List<Works.Project> list = new ArrayList<>(s.projects());
			list.add(project);
			return s.withProjects(list);
		});
		Planner.forget(f.id());
		save(server);
		JaymosKingdoms.LOGGER.info("{}'s builders take {}'s commission: {} at {}", f.name(), o.ownerName, o.entry, o.origin);
	}

	// ---- the crew's hooks ---------------------------------------------------------------------------------------------

	/** The foreman staked {@code o}'s site out. */
	static void staked(MinecraftServer server, Order o) {
		o.news |= STAKED;
		save(server);
	}

	/** The first block of {@code o}'s building is laid: from now a calling off costs the first half. */
	static void laid(MinecraftServer server, Order o) {
		if (!o.laid) {
			o.laid = true;
			save(server);
		}
	}

	/** The crew are out of {@code item} at {@code o}'s crate. */
	static void outOf(MinecraftServer server, Order o, Item item) {
		String key = Materials.key(item);
		if ((o.news & SHORT) == 0 || !o.shortOf.equals(key)) {
			o.news |= SHORT;
			o.shortOf = key;
			save(server);
		}
	}

	/** The crew finished {@code o}'s building: its groundwork next (a mending is done). */
	static void finished(ServerLevel level, Faction f, Order o) {
		MinecraftServer server = level.getServer();
		HouseSites.strike(level, o);
		if (o.kind == GROW) {
			grew(level, f, o);
			return;
		}
		if (o.kind == MEND) {
			o.news |= MENDED;
			Order house = get(server, o.parent);
			if (house != null) {
				house.news |= MENDED;
			}
			all(server).remove(o.id);
			save(server);
			return;
		}
		o.stage = GROUNDWORK;
		o.step = 0;
		save(server);
	}

	/**
	 * {@code o}'s project was dropped by the crew (its design gone): it's called off, paid back as a calling off is
	 * ({@link #callOff}): before the first block the fee and the walk, and always what's not been carted of the materials
	 * bought; out of the town's treasury, to the owner's purse or, away, their bank account ({@link #refund}).
	 */
	static void lost(ServerLevel level, Order o) {
		MinecraftServer server = level.getServer();
		if (o.stage != BUILDING) {
			return;
		}
		Faction f = Factions.get(server, o.faction);
		long back = (o.laid ? 0L : o.paid + o.travel) + Math.max(0L, o.goods - o.delivered);
		refund(server, f, o, back);
		if (o.gift) {
			GiftHouses.reoffer(server, o.owner, o.faction);
		}
		HouseSites.strike(level, o);
		all(server).remove(o.id);
		save(server);
	}

	/**
	 * {@code o}'s town fell (or is gone) with it still open: a house being built is dropped as {@link #lost} drops it (paid
	 * back, a gift house offered again, the camp struck), and, when its site is loaded, its stakes pulled and what was
	 * carted onto its pile put back in the crate ({@link Construction#cancel}); a planned gift house is offered again.
	 * Then it leaves the book.
	 */
	private static void fell(ServerLevel level, @Nullable Faction f, Order o) {
		MinecraftServer server = level.getServer();
		if (o.stage == BUILDING) {
			Works.Project p = f == null ? null : project(server, o);
			if (p != null && of(server, f.id(), p) == o && siteLoaded(level, p, o)) {
				Construction.cancel(level, f, p);
			} else {
				lost(level, o);
			}
		} else if (o.stage == PLANNED && o.gift) {
			GiftHouses.reoffer(server, o.owner, o.faction);
		} else if ((o.stage == GROUNDWORK || o.stage == AWAITING) && f != null && !keep(level, f, o)) {
			// (its land isn't loaded: waits for it)
			return;
		}
		all(server).remove(o.id);
	}

	/**
	 * {@code o}'s house (or wing) stood finished when its town fell, with nobody left to take the second half: it's its
	 * owner's for what they paid, as a hand-over makes it ({@link #handOver}), but with no key to give its doors are
	 * unlocked (a wing's keep the house's own key). False, and nothing done, while its land isn't loaded.
	 */
	private static boolean keep(ServerLevel level, Faction f, Order o) {
		MinecraftServer server = level.getServer();
		if (!Loaded.made(level, o.min, o.max)) {
			return false;
		}
		BlockPos middle = new BlockPos((o.min.getX() + o.max.getX()) / 2, o.min.getY() + 1, (o.min.getZ() + o.max.getZ()) / 2);
		if (o.kind == WING) {
			Order house = get(server, o.parent);
			Landlord.widen(level, o.owner, house != null ? house.min : o.min, house != null ? house.max : o.max, o.min, o.max);
			return true;
		}
		Planner.Layout l = layout(level, f, o);
		if (l != null) {
			for (Planner.Op op : l.ops()) {
				if (op.state().getBlock() instanceof DoorBlock) {
					Locks.remove(level, op.pos());
				}
			}
		}
		Landlord.own(level, f, o.owner, o.min, o.max, o.paid + o.travel + o.goods);
		stand(level, f, o, null);
		ServerPlayer owner = server.getPlayerList().getPlayer(o.owner);
		if (owner != null && Homesteads.of(level, o.owner) == null) {
			Homesteads.grant(owner, level, middle);
		}
		if (o.gift) {
			GiftHouses.handed(server, o.owner, f.id(), middle);
		}
		JaymosKingdoms.LOGGER.info("{}'s {} at {} is theirs: {} fell before the second half", o.ownerName, o.entry, o.origin, f.name());
		return true;
	}

	/** Every chunk {@code p}'s stakes, {@code o}'s crate and its origin stand in is loaded. */
	private static boolean siteLoaded(ServerLevel level, Works.Project p, Order o) {
		for (BlockPos stake : p.stakes()) {
			if (!Loaded.made(level, stake)) {
				return false;
			}
		}
		return Loaded.made(level, o.origin) && (o.crate == null || Loaded.made(level, o.crate));
	}

	// ---- calling off, handing over, mending -------------------------------------------------------------------------

	private static long teardownFee(ServerLevel level, ServerPlayer player, Faction f, Order o) {
		return Math.round(laidCount(level, f, o) * perBlock(level.getServer(), f, player) * TEARDOWN_SHARE);
	}

	/** How many of {@code o}'s blocks stand as the crew laid them. */
	private static int laidCount(ServerLevel level, Faction f, Order o) {
		Planner.Layout l = layout(level, f, o);
		int n = 0;
		if (l != null) {
			for (Planner.Op op : l.ops()) {
				if (level.getBlockState(op.pos()) == op.state()) {
					n++;
				}
			}
		}
		return n;
	}

	/** {@code o}'s layout as it was set. */
	static Planner.@Nullable Layout layout(ServerLevel level, Faction f, Order o) {
		Blueprint bp = blueprint(level, f, o.entry, o.variant);
		return bp == null ? null : Planner.layout(level, f, o.entry, bp, o.origin, o.rotation(), false, false);
	}

	/**
	 * Calls {@code id} off: before the first block, everything back (the fee, the walk, what's not yet been carted of the
	 * materials bought; the crate's yours); after, only what wasn't carted, and what's laid stays (or, {@code down}, is
	 * taken down for a fee).
	 */
	private static void callOff(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id, boolean down) {
		MinecraftServer server = level.getServer();
		Order o = get(server, id);
		if (o == null || !o.owner.equals(player.getUUID()) || o.stage != PLANNED && o.stage != BUILDING) {
			return;
		}
		if (o.stage == BUILDING) {
			long back = (o.laid ? 0L : o.paid + o.travel) + Math.max(0L, o.goods - o.delivered);
			if (down) {
				long fee = teardownFee(level, player, f, o);
				if (!Money.charge(player, f, fee)) {
					player.sendOverlayMessage(t("plan.poor", Money.text(f, fee)));
					return;
				}
				toTown(server, f, fee);
			}
			if (back > 0L) {
				Money.pay(player, f, back);
				toTown(server, f, -back);
			}
			Works.Project p = project(server, o);
			// (taken out of the book first: Construction then gives the pile back to the crate, and tells nobody)
			o.stage = down ? TEARDOWN : PLANNED;
			o.step = 0;
			if (p != null) {
				Construction.cancel(level, f, p, o);
			}
			HouseSites.strike(level, o);
		}
		if (o.gift) {
			GiftHouses.reoffer(server, player.getUUID(), f.id());
		}
		if (o.stage != TEARDOWN) {
			all(server).remove(o.id);
		}
		save(server);
		level.playSound(null, speaker.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
		say(level, speaker, player, down ? "called_off.down" : "called_off." + level.getRandom().nextInt(2));
	}

	/** The second half paid: the key, the house theirs (and their homestead if they had none), to let through the steward. */
	private static void handOver(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id) {
		MinecraftServer server = level.getServer();
		Order o = get(server, id);
		if (o == null || !o.owner.equals(player.getUUID()) || o.stage != AWAITING) {
			return;
		}
		long due = o.fee - o.paid;
		if (due > 0L && !Money.charge(player, f, due)) {
			player.sendOverlayMessage(t("plan.poor", Money.text(f, due)));
			return;
		}
		if (due > 0L) {
			toTown(server, f, due);
		} else {
			// (paid more than the fee came to, as a refused cellar's digging came off it after the first half: it goes back)
			refund(server, f, o, -due);
		}
		o.paid = o.fee;
		o.stage = HANDED;
		save(server);
		ServerLevel world = Factions.level(server);
		BlockPos middle = new BlockPos((o.min.getX() + o.max.getX()) / 2, o.min.getY() + 1, (o.min.getZ() + o.max.getZ()) / 2);
		if (o.kind == WING) {
			Order house = get(server, o.parent);
			Landlord.widen(world, o.owner, house != null ? house.min : o.min, house != null ? house.max : o.max, o.min, o.max);
			say(level, speaker, player, "handed.wing");
		} else {
			ItemStack key = new ItemStack(Locks.KEY);
			key.set(Locks.LOCK_ID, o.key);
			give(player, key);
			boolean home = Homesteads.of(world, player.getUUID()) == null && Homesteads.grant(player, world, middle);
			Landlord.own(world, f, o.owner, o.min, o.max, o.fee + o.travel + o.goods);
			stand(world, f, o, null);
			if (o.gift) {
				GiftHouses.handed(server, player.getUUID(), f.id(), middle);
			}
			say(level, speaker, player, home ? "handed.home" : "handed." + level.getRandom().nextInt(2));
		}
		level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.PLAYERS, 0.8F, 1.0F);
		JaymosKingdoms.LOGGER.info("{} takes the keys to their {} at {} from {}", o.ownerName, o.entry, o.origin, f.name());
	}

	/** How many of house {@code o}'s blocks are gone (burnt, broken): what a mending lays again. */
	private static int missing(ServerLevel level, Faction f, Order o) {
		if (!Loaded.made(level, o.min, o.max)) {
			return 0;
		}
		Planner.Layout l = layout(level, f, o);
		int n = 0;
		if (l != null) {
			for (Planner.Op op : l.ops()) {
				BlockState there = level.getBlockState(op.pos());
				if (op.cost() != null && there != op.state() && Construction.clearable(there)) {
					n++;
				}
			}
		}
		return n;
	}

	/** How a mending's materials come, then it's paid in full and the crew go to it. */
	private static void mendTerms(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id) {
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(t("mend.bring"), p -> mend(level, p, speaker, f, id, false)));
		choices.add(Menus.Choice.of(t("mend.buy"), p -> mend(level, p, speaker, f, id, true)));
		choices.add(Menus.Choice.of(t("back"), p -> one(level, p, speaker, f, id)));
		Menus.ask(player, speaker, t("mend.words"), choices);
	}

	private static void mend(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id, boolean buy) {
		MinecraftServer server = level.getServer();
		Order house = get(server, id);
		if (house == null || !house.owner.equals(player.getUUID()) || house.stage != HANDED || refusal(server, player, f, false) != null) {
			return;
		}
		Planner.Layout l = layout(level, f, house);
		if (l == null) {
			return;
		}
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int n = 0;
		for (Planner.Op op : l.ops()) {
			BlockState there = level.getBlockState(op.pos());
			if (op.cost() != null && there != op.state() && Construction.clearable(there)) {
				n++;
				eighths.merge(op.cost().item(), op.cost().eighths(), Integer::sum);
			}
		}
		if (n == 0) {
			one(level, player, speaker, f, id);
			return;
		}
		int distance = (int)Math.sqrt(Builders.depot(f).distSqr(house.origin.atY(Builders.depot(f).getY())));
		long fee = (long)n * perBlock(server, f, player);
		long walk = travel(distance);
		long goods = buy ? goods(server, eighths) : 0L;
		long due = fee + walk + goods;
		if (!Money.charge(player, f, due)) {
			player.sendOverlayMessage(t("plan.poor", Money.text(f, due)));
			return;
		}
		toTown(server, f, due);
		Order o = new Order();
		o.id = Long.toString(next++);
		o.faction = f.id();
		o.owner = player.getUUID();
		o.ownerName = player.getGameProfile().name();
		o.entry = house.entry;
		o.variant = house.variant;
		o.kind = MEND;
		o.parent = house.id;
		o.buy = buy;
		o.stage = BUILDING;
		o.origin = house.origin;
		o.rotation = house.rotation;
		o.min = house.min;
		o.max = house.max;
		o.height = house.height;
		o.far = distance > NEAR;
		o.fee = fee;
		o.paid = fee;
		o.travel = walk;
		o.goods = goods;
		o.blocks = n;
		o.laid = true;
		o.key = house.key;
		// (the house's crate, if it still stands, takes the materials again)
		o.crate = house.crate;
		all(server).put(o.id, o);
		// (nothing to stake: the crate and any camp go up now)
		start(server, f, o, Works.PREP);
		HouseSites.pitch(level, f, o, l);
		say(level, speaker, player, "mend.ordered");
	}

	// ---- growing a guild tavern ---------------------------------------------------------------------------------------

	/**
	 * {@code player} bought {@code b}, the town's guild tavern ({@link Landlord}): it's kept as a handed order of theirs, so
	 * the town's builders can grow it as they would one they'd built for them.
	 */
	static void adopt(ServerLevel level, Faction f, ServerPlayer player, Works.Built b) {
		MinecraftServer server = level.getServer();
		Order o = new Order();
		all(server);
		o.id = Long.toString(next++);
		o.faction = f.id();
		o.owner = player.getUUID();
		o.ownerName = player.getGameProfile().name();
		o.entry = b.entry();
		o.variant = b.variant();
		o.kind = NEW;
		o.stage = HANDED;
		o.origin = b.min();
		o.rotation = b.rotation().orElse(Rotation.NONE).ordinal();
		o.min = b.min();
		o.max = b.max();
		o.height = b.max().getY() - b.min().getY() + 1;
		o.laid = true;
		long key = level.getRandom().nextLong();
		o.key = key == 0L ? 1L : key;
		o.done = Deeds.today(server);
		all(server).put(o.id, o);
		save(server);
	}

	/** {@code owner}'s own guild tavern, handed over to them, that {@code at} stands in; or null ({@link TavernMembers}). */
	static @Nullable Order guildAt(MinecraftServer server, UUID owner, BlockPos at) {
		for (Order o : all(server).values()) {
			if (o.stage == HANDED && o.owner.equals(owner) && guild(o) && BoundingBox.fromCorners(o.min, o.max).isInside(at)) {
				return o;
			}
		}
		return null;
	}

	/** {@code o} is a guild tavern ({@link GuildTaverns}). */
	static boolean guild(Order o) {
		return o.entry.equals(Planner.TAVERN) && GuildTaverns.marked(o.variant);
	}

	/**
	 * The next tier of {@code house}, a guild tavern, laid round it as it stands: their tiers were drawn each round the
	 * last, so the old house's blocks fall where the bigger one has the same ({@link GuildTaverns#within}). Null if
	 * there's no bigger tier or it can't be drawn.
	 */
	static Planner.@Nullable Layout grown(ServerLevel level, Faction f, Order house) {
		int tier = GuildTaverns.tierOf(house.variant);
		if (!guild(house) || tier >= GuildTaverns.TIERS) {
			return null;
		}
		Blueprint small = blueprint(level, f, house.entry, house.variant), big = blueprint(level, f, house.entry, bigger(level, f, house));
		if (small == null || big == null || small.blocks().isEmpty()) {
			return null;
		}
		int[] d = GuildTaverns.within(tier, small, big);
		Rotation r = house.rotation();
		BlockPos p = small.blocks().getFirst().offset();
		BlockPos q = p.offset(d[0], d[1], d[2]);
		// (the same block of both, where it stands now and where the bigger one has it: the bigger one's corner follows)
		BlockPos origin = house.origin.offset(Planner.turn(small, p, r)).subtract(Planner.turn(big, q, r));
		return Planner.layout(level, f, house.entry, big, origin, r, false, false);
	}

	/** The variant of the tier after {@code house}'s, in the same house's colours. */
	private static long bigger(ServerLevel level, Faction f, Order house) {
		return GuildTaverns.withHouse(GuildTaverns.variant(GuildTaverns.tierOf(house.variant) + 1), GuildTaverns.houseOf(level, f, house.variant));
	}

	/** What growing costs: the blocks to lay (those not already right) and their materials, as {@link #mend} counts them. */
	private static int growCount(ServerLevel level, Planner.Layout l, Map<Item, Integer> eighths) {
		int n = 0;
		for (Planner.Op op : l.ops()) {
			BlockState there = level.getBlockState(op.pos());
			if (op.cost() != null && there != op.state() && Construction.clearable(there)) {
				n++;
				eighths.merge(op.cost().item(), op.cost().eighths(), Integer::sum);
			}
		}
		return n;
	}

	/** Something else (another order's site) stands where the bigger tavern would. */
	private static boolean inTheWay(MinecraftServer server, Order house, Planner.Layout l) {
		BoundingBox grown = BoundingBox.fromCorners(l.min(), l.max().atY(l.min().getY() + l.height()));
		for (Order o : all(server).values()) {
			if (o != house && !o.id.equals(house.id) && o.stage != PLANNED && o.stage != LOST && !house.id.equals(o.parent)
				&& grown.intersects(BoundingBox.fromCorners(o.min, o.max))) {
				return true;
			}
		}
		return false;
	}

	private static void growTerms(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id) {
		MinecraftServer server = level.getServer();
		Order house = get(server, id);
		Planner.Layout l = house == null ? null : grown(level, f, house);
		if (l == null) {
			one(level, player, speaker, f, id);
			return;
		}
		if (inTheWay(server, house, l)) {
			say(level, speaker, player, "grow.in_way");
			return;
		}
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int n = growCount(level, l, eighths);
		long fee = (long)n * perBlock(server, f, player);
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(t("grow.bring"), p -> grow(level, p, speaker, f, id, false)));
		choices.add(Menus.Choice.of(t("grow.buy", Money.text(f, goods(server, eighths))), p -> grow(level, p, speaker, f, id, true)));
		choices.add(Menus.Choice.of(t("back"), p -> one(level, p, speaker, f, id)));
		Menus.ask(player, speaker, t("grow.words", GuildTaverns.tierOf(house.variant) + 1, n, Money.text(f, fee)), choices);
	}

	/** The bigger tavern is ordered: paid in full (as a mending is), and the crew go to it. */
	private static void grow(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, String id, boolean buy) {
		MinecraftServer server = level.getServer();
		Order house = get(server, id);
		if (house == null || !house.owner.equals(player.getUUID()) || house.stage != HANDED || refusal(server, player, f, false) != null) {
			return;
		}
		Planner.Layout l = grown(level, f, house);
		if (l == null || inTheWay(server, house, l)) {
			return;
		}
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int n = growCount(level, l, eighths);
		int distance = (int)Math.sqrt(Builders.depot(f).distSqr(house.origin.atY(Builders.depot(f).getY())));
		long fee = (long)n * perBlock(server, f, player);
		long walk = travel(distance);
		long goods = buy ? goods(server, eighths) : 0L;
		long due = fee + walk + goods;
		if (!Money.charge(player, f, due)) {
			player.sendOverlayMessage(t("plan.poor", Money.text(f, due)));
			return;
		}
		toTown(server, f, due);
		Order o = new Order();
		o.id = Long.toString(next++);
		o.faction = f.id();
		o.owner = player.getUUID();
		o.ownerName = player.getGameProfile().name();
		o.entry = house.entry;
		o.variant = bigger(level, f, house);
		o.kind = GROW;
		o.parent = house.id;
		o.buy = buy;
		o.stage = BUILDING;
		o.origin = l.min();
		o.rotation = house.rotation;
		o.height = l.height();
		o.min = l.min();
		o.max = l.max().atY(l.min().getY() + Math.max(0, l.height() - 1));
		o.far = distance > NEAR;
		o.fee = fee;
		o.paid = fee;
		o.travel = walk;
		o.goods = goods;
		o.blocks = n;
		o.laid = true;
		o.key = house.key;
		o.crate = house.crate;
		all(server).put(o.id, o);
		start(server, f, o, Works.PREP);
		HouseSites.pitch(level, f, o, l);
		say(level, speaker, player, "grow.ordered");
	}

	/** {@code o}, a growing, is done: the tavern is the bigger tier now, and the town's record of the smaller one goes. */
	private static void grew(ServerLevel level, Faction f, Order o) {
		MinecraftServer server = level.getServer();
		Order house = get(server, o.parent);
		if (house != null) {
			BlockPos oldMin = house.min, oldMax = house.max;
			// (its colours may have been changed while the crew were at it)
			house.variant = GuildTaverns.withHouse(o.variant, GuildTaverns.houseOf(level, f, house.variant));
			house.origin = o.origin;
			house.min = o.min;
			house.max = o.max;
			house.height = o.height;
			house.news |= GROWN;
			// (the property grows with it: Landlord)
			Landlord.widen(level, house.owner, oldMin, oldMax, house.min, house.max);
			stand(level, f, house, oldMin);
		}
		all(server).remove(o.id);
		save(server);
	}

	/**
	 * {@code o}, a player's guild tavern, stands in the town's book as one of its buildings (as the town's own tavern
	 * would), so its suppers, its company and the townsfolk's meals find it ({@link Meals#eateries}); {@code was}, if
	 * not null, is where the smaller tier it grew from stood, whose record it takes the place of.
	 */
	private static void stand(ServerLevel level, Faction f, Order o, @Nullable BlockPos was) {
		if (!guild(o) || o.kind != NEW) {
			return;
		}
		Works.update(level.getServer(), f.id(), s -> {
			List<Works.Built> built = new ArrayList<>(s.built());
			built.removeIf(b -> b.entry().equals(Planner.TAVERN) && GuildTaverns.marked(b.variant()) && (b.min().equals(o.min) || b.min().equals(was)));
			built.add(new Works.Built(o.entry, o.min, o.max, java.util.Optional.of(o.rotation()), o.variant, 0L, level.getGameTime()));
			return s.withBuilt(built);
		});
		Planner.forget(f.id());
	}

	// ---- the round --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 20 != 0 && now % STEP_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		boolean round = now % 20 == 0;
		boolean changed = false;
		for (Order o : new ArrayList<>(all(server).values())) {
			Faction f = Factions.get(server, o.faction);
			if (f == null || f.fallen()) {
				if (o.active()) {
					fell(level, f, o);
					changed = true;
				}
				continue;
			}
			switch (o.stage) {
				case BUILDING -> {
					if (round) {
						HouseSites.keep(level, f, o);
						if (now % 100 == 0) {
							changed |= HouseSites.deliver(level, f, o);
						}
					}
				}
				case GROUNDWORK -> {
					HouseSites.keepSite(level, o);
					if (now % STEP_TICKS == 0 && Loaded.made(level, o.min.offset(-HouseSites.YARD - 1, 0, -HouseSites.YARD - 1),
						o.max.offset(HouseSites.YARD + 1, 0, HouseSites.YARD + 1))) {
						if (!o.grounded && HouseSites.groundwork(level, f, o)) {
							o.grounded = true;
						}
						// (then the cellar, a column a step, when it has one)
						if (o.grounded && HouseCellars.dig(level, f, o)) {
							awaiting(level, f, o);
						}
						changed = true;
					}
				}
				case TEARDOWN -> {
					HouseSites.keepSite(level, o);
					if (now % STEP_TICKS == 0 && Loaded.made(level, o.min, o.max)) {
						if (HouseSites.takeDown(level, f, o)) {
							all(server).remove(o.id);
						}
						changed = true;
					}
				}
				case AWAITING -> {
					if (round && Deeds.today(server) >= o.done + WAIT_DAYS) {
						forfeit(level, f, o);
						changed = true;
					}
				}
				default -> {
				}
			}
			if (round && o.news != 0 && now % 40 == 0) {
				changed |= tell(level, f, o);
			}
		}
		if (changed) {
			save(server);
		}
	}

	/** Groundwork done: the doors locked to its key, and the house waits for the second half. */
	private static void awaiting(ServerLevel level, Faction f, Order o) {
		Planner.Layout l = layout(level, f, o);
		if (l != null) {
			for (Planner.Op op : l.ops()) {
				BlockState state = level.getBlockState(op.pos());
				if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
					Locks.put(level, op.pos(), new Locks.Fitted(o.key, Locks.kind(o.key), Locks.FORGED_LEVEL, -1, true, false));
				}
			}
		}
		o.done = Deeds.today(level.getServer());
		o.news |= DONE;
		if (o.gift) {
			// (nothing left to pay: it waits only for the owner to take it)
			o.done = Long.MAX_VALUE / 2;
		}
		o.stage = AWAITING;
		level.playSound(null, l != null ? l.center() : o.origin, SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
	}

	/** Not paid for in time: the house is the town's (its steward may sell or let it), unlocked, and no longer the player's. */
	private static void forfeit(ServerLevel level, Faction f, Order o) {
		MinecraftServer server = level.getServer();
		Planner.Layout l = layout(level, f, o);
		if (l != null && Loaded.made(level, o.min, o.max)) {
			for (Planner.Op op : l.ops()) {
				Placed.forget(level, op.pos());
				if (op.state().getBlock() instanceof DoorBlock) {
					Locks.remove(level, op.pos());
				}
			}
		} else if (l != null) {
			// (its land isn't loaded: waits for it)
			return;
		}
		if (o.kind == NEW) {
			Works.update(server, f.id(), s -> {
				List<Works.Built> built = new ArrayList<>(s.built());
				built.add(new Works.Built(o.entry, o.min, o.max, java.util.Optional.of(o.rotation()), o.variant, 0L, level.getGameTime()));
				return s.withBuilt(built);
			});
		}
		// (kept till its owner has heard, then gone from the book)
		o.news = FORFEIT;
		o.stage = LOST;
		JaymosKingdoms.LOGGER.info("{}'s {} at {} was never paid for: it's {}'s now", o.ownerName, o.entry, o.origin, f.name());
	}

	/** News of {@code o} to its owner, if they're near one of the town's builders (the foreman first). */
	private static boolean tell(ServerLevel level, Faction f, Order o) {
		MinecraftServer server = level.getServer();
		ServerPlayer owner = server.getPlayerList().getPlayer(o.owner);
		if (owner == null || owner.level() != level) {
			return false;
		}
		LivingEntity speaker = null;
		for (Worker w : Workers.near(level, owner.getBoundingBox().inflate(NEWS_REACH), x -> x.isAlive() && x.factionId() == f.id() && Folk.isBuilder(x.role()))) {
			if (speaker == null || w.role() == Folk.FOREMAN) {
				speaker = w.mob();
			}
		}
		if (speaker == null) {
			return false;
		}
		String key;
		Object[] args = {};
		int bit;
		if ((o.news & STAKED) != 0) {
			bit = STAKED;
			key = "news.staked." + level.getRandom().nextInt(2);
		} else if ((o.news & SHORT) != 0) {
			bit = SHORT;
			if (!HouseSites.waiting(o, level.getGameTime()) || o.stage != BUILDING) {
				o.news &= ~SHORT;
				return true;
			}
			Item lacking = Materials.item(o.shortOf);
			// (bought: the stores ran short, or all that was paid for is carted and the rest is the owner's to bring)
			boolean billed = o.buy && !o.gift && o.goods - o.delivered < Math.max(1L, Economy.worth(server, lacking));
			key = billed ? "news.short_paid" : o.buy ? "news.short_stores" : "news.short." + level.getRandom().nextInt(2);
			args = new Object[] {Component.translatable(lacking.getDescriptionId())};
		} else if ((o.news & DONE) != 0) {
			bit = DONE;
			key = o.gift ? "news.done_gift" : "news.done." + level.getRandom().nextInt(2);
			args = new Object[] {Money.text(f, Math.max(0L, o.fee - o.paid)), WAIT_DAYS};
		} else if ((o.news & MENDED) != 0) {
			bit = MENDED;
			key = "news.mended";
		} else if ((o.news & GROWN) != 0) {
			bit = GROWN;
			key = "news.grown";
		} else if ((o.news & NO_CELLAR) != 0) {
			bit = NO_CELLAR;
			key = "news.no_cellar";
		} else if ((o.news & MINED) != 0) {
			bit = MINED;
			key = "news.mined";
		} else if ((o.news & FORFEIT) != 0) {
			Speech.sayTo(level, speaker, owner, t("news.forfeit", WAIT_DAYS), Speech.RED);
			all(server).remove(o.id);
			return true;
		} else {
			o.news = 0;
			return true;
		}
		Speech.sayTo(level, speaker, owner, t(key, args), Speech.GOLD);
		o.news &= ~bit;
		return true;
	}
}
