package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What every side with camps lives on (Andy's picks e1-e4, 2026-12-23, after enRAGE's strongbox camp and supply camp;
 * kingdoms have treasuries already, the camps had nothing). A side is a {@link Rivals} ladder: a goblin or orc tribe, a
 * barbarian warband, an illager host, a pirate crew.
 * <ul>
 * <li><b>Who keeps them</b> (e1): each side keeps its coin in a strongbox at one of its camps and its stores at one (the
 * same camp only if it has but one), with two more of its fighters set to stand by each. Only its captains and one in four
 * of its people know which camps ({@link #knows}).</li>
 * <li><b>What they do</b> (e2): short of stores ({@link #SHORT}), its people carry poorer arms and less armour
 * ({@link #kit}) and half its raids and hunting bands stay home ({@link #holdsBack}). Coin hires: each day a camp grows and
 * each captain who rises costs coin, and a side whose strongbox is empty grows and fills its ladder at a third the pace
 * ({@link #growth}, {@link #hires}). A side that's beaten in the field is as one short of stores for {@link #BEATEN_DAYS}
 * days.</li>
 * <li><b>Robbing it</b> (e3): the strongbox is a real chest of copper bits by the camp's middle and the stores a real
 * barrel of bread and arrows. Empty either, or break or burn it, and the side is that much poorer, moves it to another
 * camp, and holds it against whoever was standing there ({@link #bitter}).</li>
 * <li><b>Supply carts</b> (e4): every other day the camp with the stores sends a loaded cart with two riders along the
 * road to another of the side's camps ({@link Caravans}). Break it open and its load is yours, the side's stores fall, and
 * its grudge rises.</li>
 * </ul>
 * The standings between sides and their wars are in {@link SideWars}, saved with this.
 * <p>Cost: nothing each tick. Every {@link #SCAN} ticks, each player is weighed against each side's two camps (a few
 * dozen distance checks), and a chest is read only when a player is within {@link #NEAR} of it. Once a day each side's
 * book is brought up to date.
 */
public final class Sides extends SavedData {
	/** The most coin a strongbox holds (copper bits), what a new side has, what each camp brings in a day, and what a hire costs. */
	static final int COIN_MOST = 600, COIN_START = 240, COIN_DAY = 6, HIRE = 40, GROW_COST = 8;
	/** Stores, out of a hundred: what a new side has, what each camp lays by in a day, and below what it goes short. */
	static final int STORES_MOST = 100, STORES_START = 70, STORES_DAY = 4, SHORT = 35;
	/** Days a side beaten in the field is weaker for. */
	static final int BEATEN_DAYS = 4;
	/** What it holds against whoever robbed its strongbox, burned its stores, broke open its cart or broke a truce with one of its own. */
	static final int ROBBED = 12, BURNED = 16, CART_ROBBED = 8, TRUCE_BROKEN = 10;
	/** The grudge at which a side that isn't a tribe (those hunt already: {@link Tribes}) sends a few after you, and how many days between. */
	static final int HUNT_AT = 30, HUNT_DAYS = 2, HUNTERS = 3;
	/** How often (ticks) players are weighed against the camps, how near (blocks) a box is looked at, and how near its robber stands. */
	static final int SCAN = 100;
	static final double NEAR = 80.0, THIEF = 12.0, BREAKER = 32.0;
	/** A supply cart: days between, what it carries, how much the stores fall when it's lost and rise when it's in. */
	static final int CART_DAYS = 2, CART_LOST = 15, CART_IN = 3;
	static final Map<String, Integer> CART_LOAD = Map.of("minecraft:bread", 32, "minecraft:cooked_beef", 16, "minecraft:arrow", 32, "minecraft:leather", 8);
	/** The fighters set by a box, their tag, and a fighter's who was given poorer kit already. */
	static final int BOX_GUARDS = 2;
	static final String GUARD_TAG = "jaymoskingdoms.box_guard", KIT_TAG = "jaymoskingdoms.short_kit", HUNT_TAG = "jaymoskingdoms.side_hunter";

	/** One side's book. */
	static final class Book {
		int coinCamp = -1, storeCamp = -1, coin = COIN_START, stores = STORES_START, run = -1;
		long beaten = -1L, cartDay = -100L, guardDay = -100L, hunted = -100L;
		@Nullable BlockPos coinAt, storeAt;
		final Map<UUID, Integer> grudge = new HashMap<>();
	}

	private static final Codec<Sides> CODEC = CompoundTag.CODEC.xmap(Sides::fromNbt, Sides::toNbt);
	static final SavedDataType<Sides> TYPE = new SavedDataType<>(JaymosKingdoms.id("sides"), Sides::new, CODEC, DataFixTypes.LEVEL);

	final Map<String, Book> books = new LinkedHashMap<>();
	/** Standings that have moved from where they start, and the wars on ({@link SideWars}). */
	final Map<String, Integer> standings = new HashMap<>();
	final Map<String, SideWars.War> wars = new LinkedHashMap<>();
	long day = -1L;
	/** What each box held when last looked at (not saved: read again when a player comes near). */
	private final Map<String, Integer> lastCoin = new HashMap<>(), lastStores = new HashMap<>();

	Sides() {
	}

	static Sides get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	/** A book of its own, not the world's: for the game tests. */
	static Sides blank() {
		return new Sides();
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Sides::tick);
		SideWars.register();
	}

	Book book(String ladder) {
		return books.computeIfAbsent(ladder, k -> new Book());
	}

	// ---- what the rest of the pack asks ------------------------------------------------------------------------------------

	/** Whether {@code ladder} is short: its stores low, or beaten in the field these last days (e2). */
	static boolean shortOf(MinecraftServer server, @Nullable String ladder) {
		if (ladder == null || !Rivals.side(ladder).camps) {
			return false;
		}
		Book b = get(server).books.get(ladder);
		return b != null && (b.stores < SHORT || b.beaten >= Deeds.today(server));
	}

	/** (From {@link Raids#start} and the tribes' hunts) a side that's short keeps half of what it would send at home. */
	static boolean holdsBack(ServerLevel level, @Nullable String ladder) {
		return shortOf(level.getServer(), ladder) && level.getRandom().nextBoolean();
	}

	/** (From {@code Captains.fill}) whether {@code ladder} can take on a new captain today: it pays, or with an empty strongbox waits two days in three. */
	static boolean hires(MinecraftServer server, String ladder) {
		if (!Rivals.side(ladder).camps) {
			return true;
		}
		Sides s = get(server);
		Book b = s.book(ladder);
		if (b.coin >= HIRE) {
			b.coin -= HIRE;
			s.setDirty();
			return true;
		}
		return Deeds.today(server) % 3L == 0L;
	}

	/** (From {@code Camps.grow}) the days of growth camp {@code camp} gets out of {@code days}: all it can pay for, and a third of the rest. */
	static int growth(MinecraftServer server, int camp, int days) {
		String ladder = Rivals.of(server, camp);
		if (ladder == null || days <= 0) {
			return days;
		}
		Sides s = get(server);
		Book b = s.book(ladder);
		int paid = Math.min(days, b.coin / GROW_COST);
		b.coin -= paid * GROW_COST;
		s.setDirty();
		int unpaid = days - paid;
		return paid + (unpaid >= 3 ? unpaid / 3 : unpaid > 0 && (Deeds.today(server) + camp) % 3L == 0L ? 1 : 0);
	}

	/**
	 * (From {@code ENTITY_LOAD}) one of a side that's short, seen for the first time: an iron weapon is a stone one, and he
	 * has no helmet or no body armour (by who he is). Captains keep what their rank gives them.
	 */
	static void kit(Entity e, ServerLevel level) {
		if (!(e instanceof Mob mob) || e.entityTags().contains(KIT_TAG) || Captains.is(e)) {
			return;
		}
		String ladder = Rivals.of(e);
		if (ladder == null || !shortOf(level.getServer(), ladder)) {
			return;
		}
		e.addTag(KIT_TAG);
		ItemStack held = mob.getMainHandItem();
		Item poorer = held.is(Items.IRON_AXE) ? Items.STONE_AXE : held.is(Items.IRON_SWORD) ? Items.STONE_SWORD : held.is(Items.STONE_AXE) ? Items.WOODEN_AXE
			: held.is(Items.STONE_SWORD) ? Items.WOODEN_SWORD : null;
		if (poorer != null) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(poorer));
		}
		mob.setItemSlot((e.getUUID().getLeastSignificantBits() & 1L) == 0L ? EquipmentSlot.HEAD : EquipmentSlot.CHEST, ItemStack.EMPTY);
	}

	/** Whether {@code e} knows where their side keeps its coin and its stores (e1): its captains, and one in four of the rest. */
	static boolean knows(Entity e) {
		return Captains.is(e) || Math.floorMod(e.getUUID().hashCode() * 31 + 7, 4) == 0;
	}

	/** The camp {@code ladder} keeps its coin at ({@code coin}) or its stores, or null. */
	static @Nullable Faction keeps(MinecraftServer server, String ladder, boolean coin) {
		Book b = get(server).books.get(ladder);
		int id = b == null ? -1 : coin ? b.coinCamp : b.storeCamp;
		Faction f = id < 0 ? null : Factions.get(server, id);
		return f == null || f.fallen() ? null : f;
	}

	/** What {@code side} holds against {@code player} over its coin, its stores, its carts and its truces. */
	static int grudge(MinecraftServer server, String side, UUID player) {
		Book b = get(server).books.get(side);
		return b == null ? 0 : b.grudge.getOrDefault(player, 0);
	}

	/** {@code side} holds {@code by} more against {@code player} (less, if negative); a tribe's own grudge moves with it. */
	static void bitter(MinecraftServer server, String side, ServerPlayer player, int by) {
		bitter(server, side, player.getUUID(), by);
	}

	static void bitter(MinecraftServer server, String side, UUID player, int by) {
		if (!Rivals.side(side).camps || by == 0) {
			return;
		}
		Sides s = get(server);
		Book b = s.book(side);
		b.grudge.merge(player, by, (a, c) -> Math.clamp(a + c, -60, 120));
		if (b.grudge.getOrDefault(player, 0) == 0) {
			b.grudge.remove(player);
		}
		s.setDirty();
		if (Rivals.tribe(side)) {
			Tribes.add(server, player, side, by);
		}
	}

	// ---- supply carts (e4) -------------------------------------------------------------------------------------------------

	/** Whether caravan {@code id} is a side's supply cart. */
	static boolean supply(MinecraftServer server, int id) {
		if (id < 0) {
			return false;
		}
		for (Book b : get(server).books.values()) {
			if (b.run == id) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable String sideOfRun(Sides s, int id) {
		for (Map.Entry<String, Book> e : s.books.entrySet()) {
			if (e.getValue().run == id) {
				return e.getKey();
			}
		}
		return null;
	}

	/** (From {@code Caravans.arrive}) a supply cart is in: the side's stores are the better for it. */
	static void cartIn(MinecraftServer server, int id) {
		Sides s = get(server);
		String side = sideOfRun(s, id);
		if (side != null) {
			Book b = s.book(side);
			b.run = -1;
			b.stores = Math.min(STORES_MOST, b.stores + CART_IN);
			s.setDirty();
		}
	}

	/** (From {@code Caravans.robbed}) {@code player} broke open a supply cart: the stores it carried are lost to the side, and it knows who. */
	static void cartRobbed(ServerLevel level, int id, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		Sides s = get(server);
		String side = sideOfRun(s, id);
		if (side == null) {
			return;
		}
		Book b = s.book(side);
		b.stores = Math.max(0, b.stores - CART_LOST);
		s.setDirty();
		bitter(server, side, player, CART_ROBBED);
	}

	private static void sendCart(ServerLevel level, Sides s, String ladder, Book b, List<Faction> camps, long today) {
		MinecraftServer server = level.getServer();
		if (b.run >= 0 && Caravans.get(server, b.run) == null) {
			// (lost on the road, or home)
			b.run = -1;
		}
		Faction from = b.storeCamp < 0 ? null : Factions.get(server, b.storeCamp);
		if (b.run >= 0 || camps.size() < 2 || from == null || today - b.cartDay < CART_DAYS || b.stores < CART_LOST) {
			return;
		}
		Faction to = null;
		for (Faction f : camps) {
			if (f.id() != from.id() && (to == null || Raids.horizontal(f.seat(), from.seat()) < Raids.horizontal(to.seat(), from.seat()))) {
				to = f;
			}
		}
		if (to == null || Raids.horizontal(to.seat(), from.seat()) >= Raids.NO_ROAD) {
			return;
		}
		for (Caravans.Caravan out : Caravans.all(server)) {
			if (out.home() == from.id()) {
				// (its trade is on the road: the stores wait for the carts to come home)
				return;
			}
		}
		long next = Caravans.ledger(server).next().getOrDefault(Integer.toString(from.id()), level.getGameTime());
		Caravans.Caravan c = Caravans.launch(level, from, to, List.of(new HashMap<>(CART_LOAD)), BOX_GUARDS, true, TradeRoutes.CART, next);
		b.run = c.id();
		b.cartDay = today;
		s.setDirty();
		JaymosKingdoms.LOGGER.info("{} sends a supply cart from {} to {}", Rivals.name(ladder).getString(), from.name(), to.name());
	}

	// ---- each day ------------------------------------------------------------------------------------------------------------

	/** Every side with a standing camp, by its ladder. */
	static Map<String, List<Faction>> standing(MinecraftServer server) {
		Map<String, List<Faction>> out = new LinkedHashMap<>();
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = f.fallen() ? null : Camps.data(server, f.id());
			String ladder = data == null || data.clearedAt() >= 0 ? null : Rivals.of(server, f.id());
			if (ladder != null) {
				out.computeIfAbsent(ladder, k -> new ArrayList<>()).add(f);
			}
		}
		return out;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN != 0) {
			return;
		}
		Sides s = get(server);
		long today = Deeds.today(server);
		ServerLevel level = Factions.level(server);
		if (s.day != today) {
			s.day = today;
			s.daily(level, today);
			SideWars.daily(level, s, today);
			s.setDirty();
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() != level || player.isSpectator()) {
				continue;
			}
			for (Map.Entry<String, Book> e : s.books.entrySet()) {
				Book b = e.getValue();
				s.box(level, player, e.getKey(), b, true, today);
				s.box(level, player, e.getKey(), b, false, today);
				hunt(level, s, e.getKey(), b, player, today);
			}
			SideWars.near(level, s, player, today);
		}
	}

	private void daily(ServerLevel level, long today) {
		MinecraftServer server = level.getServer();
		Map<String, List<Faction>> standing = standing(server);
		books.keySet().removeIf(k -> !standing.containsKey(k));
		for (Map.Entry<String, List<Faction>> e : standing.entrySet()) {
			List<Faction> camps = e.getValue();
			Book b = book(e.getKey());
			Set<Integer> ids = new HashSet<>();
			camps.forEach(f -> ids.add(f.id()));
			if (!ids.contains(b.coinCamp)) {
				b.coinCamp = camps.get(Math.floorMod(e.getKey().hashCode(), camps.size())).id();
				b.coinAt = null;
			}
			if (!ids.contains(b.storeCamp) || b.storeCamp == b.coinCamp && camps.size() > 1) {
				b.storeCamp = other(camps, b.coinCamp, e.getKey().hashCode() >>> 3);
				b.storeAt = null;
			}
			b.coin = Math.min(COIN_MOST, b.coin + COIN_DAY * camps.size());
			b.stores = Math.min(STORES_MOST, b.stores + STORES_DAY);
			// (a grudge nobody feeds cools a point a day)
			b.grudge.replaceAll((k, v) -> v > 0 ? v - 1 : v < 0 ? v + 1 : 0);
			b.grudge.values().removeIf(v -> v == 0);
			sendCart(level, this, e.getKey(), b, camps, today);
		}
	}

	/** One of {@code camps} that isn't {@code not} (itself, if it's the only one). */
	private static int other(List<Faction> camps, int not, int pick) {
		List<Faction> rest = camps.stream().filter(f -> f.id() != not).toList();
		return rest.isEmpty() ? not : rest.get(Math.floorMod(pick, rest.size())).id();
	}

	// ---- the strongbox and the stores, in the world (e1, e3) -----------------------------------------------------------------

	private void box(ServerLevel level, ServerPlayer player, String ladder, Book b, boolean coin, long today) {
		MinecraftServer server = level.getServer();
		int campId = coin ? b.coinCamp : b.storeCamp;
		Faction camp = campId < 0 ? null : Factions.get(server, campId);
		Camps.CampData data = camp == null ? null : Camps.data(server, campId);
		if (camp == null || data == null || player.distanceToSqr(data.center().getX() + 0.5, player.getY(), data.center().getZ() + 0.5) > NEAR * NEAR) {
			return;
		}
		String key = ladder + (coin ? "|c" : "|s");
		Map<String, Integer> last = coin ? lastCoin : lastStores;
		BlockPos at = coin ? b.coinAt : b.storeAt;
		Block block = coin ? Blocks.CHEST : Blocks.BARREL;
		if (at == null) {
			at = spot(level, data.center(), ladder.hashCode() + (coin ? 0 : 5));
			if (at == null) {
				return;
			}
			level.setBlockAndUpdate(at, block.defaultBlockState());
			if (coin) {
				b.coinAt = at;
			} else {
				b.storeAt = at;
			}
			last.remove(key);
			setDirty();
		}
		if (!level.isLoaded(at)) {
			return;
		}
		BlockState state = level.getBlockState(at);
		if (!state.is(block) || !(level.getBlockEntity(at) instanceof Container box)) {
			// (broken open or burned: what it held is gone from the side, and it won't be kept here again)
			ServerPlayer by = nearest(level, at, BREAKER);
			lost(level, ladder, b, coin, coin ? b.coin : b.stores * 6 / 10, by, coin ? ROBBED : BURNED, today);
			return;
		}
		int want = coin ? b.coin : b.stores;
		Integer had = last.get(key);
		int has = count(box, coin);
		if (had == null || has == had && has != want) {
			// (first seen since it was last far off, or the side's own comings and goings: made up to what the book says)
			fill(box, coin, want);
			last.put(key, want);
		} else if (has < had) {
			ServerPlayer by = nearest(level, at, THIEF);
			last.put(key, has);
			lost(level, ladder, b, coin, had - has, by, ROBBED, today);
			return;
		} else {
			last.put(key, has);
			if (coin) {
				b.coin = Math.min(COIN_MOST, has);
			} else {
				b.stores = Math.min(STORES_MOST, has);
			}
		}
		guards(level, ladder, b, camp, at, today);
	}

	/** {@code amount} of {@code ladder}'s coin (or stores) is gone, by {@code by} if anyone was there: it's poorer, moves it, and remembers. */
	private void lost(ServerLevel level, String ladder, Book b, boolean coin, int amount, @Nullable ServerPlayer by, int grudge, long today) {
		MinecraftServer server = level.getServer();
		if (coin) {
			b.coin = Math.max(0, b.coin - amount);
		} else {
			b.stores = Math.max(0, b.stores - amount);
		}
		List<Faction> camps = Rivals.camps(server, ladder);
		int was = coin ? b.coinCamp : b.storeCamp;
		int next = other(camps, was, (int)today);
		if (coin) {
			b.coinCamp = next;
			b.coinAt = null;
		} else {
			b.storeCamp = next;
			b.storeAt = null;
		}
		(coin ? lastCoin : lastStores).remove(ladder + (coin ? "|c" : "|s"));
		setDirty();
		if (by != null) {
			bitter(server, ladder, by, grudge);
			level.playSound(null, by.blockPosition(), SoundEvents.GOAT_HORN_BREAK, SoundSource.HOSTILE, 0.9F, 0.7F);
		}
		JaymosKingdoms.LOGGER.info("{} lost {} of its {} at camp {}; it's kept at camp {} now", Rivals.name(ladder).getString(), amount, coin ? "coin" : "stores", was, next);
	}

	private static @Nullable ServerPlayer nearest(ServerLevel level, BlockPos at, double within) {
		ServerPlayer best = null;
		double bestD = within * within;
		for (ServerPlayer p : level.players()) {
			double d = p.distanceToSqr(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
			if (!p.isSpectator() && d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** A place for a box by {@code center}: on the ground a few blocks off, where there's air to stand it. */
	private static @Nullable BlockPos spot(ServerLevel level, BlockPos center, int pick) {
		for (int i = 0; i < 12; i++) {
			int a = Math.floorMod(pick + i * 5, 12);
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				center.offset((int)Math.round(Math.cos(a * Math.PI / 6.0) * 4.0), 0, (int)Math.round(Math.sin(a * Math.PI / 6.0) * 4.0)));
			if (level.isLoaded(at) && level.getBlockState(at).isAir() && level.getBlockState(at.below()).isSolidRender() && Math.abs(at.getY() - center.getY()) <= 6) {
				return at;
			}
		}
		return null;
	}

	private static int count(Container box, boolean coin) {
		return coin ? box.countItem(com.jaymoskingdoms.money.MoneyItems.COPPER_BIT) : box.countItem(Items.BREAD);
	}

	private static void fill(Container box, boolean coin, int amount) {
		box.clearContent();
		Item item = coin ? com.jaymoskingdoms.money.MoneyItems.COPPER_BIT : Items.BREAD;
		int slot = 0;
		for (int left = amount; left > 0 && slot < box.getContainerSize(); slot++) {
			int n = Math.min(left, 64);
			box.setItem(slot, new ItemStack(item, n));
			left -= n;
		}
		if (!coin && amount > 0 && slot < box.getContainerSize()) {
			box.setItem(slot, new ItemStack(Items.ARROW, Math.clamp(amount / 2, 1, 64)));
		}
		box.setChanged();
	}

	/** Two more of the side's fighters by the box (e1), made up once a day while someone is near enough to see them. */
	private void guards(ServerLevel level, String ladder, Book b, Faction camp, BlockPos at, long today) {
		if (b.guardDay == today) {
			return;
		}
		b.guardDay = today;
		setDirty();
		int have = level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(16.0), m -> m.isAlive() && m.entityTags().contains(GUARD_TAG)).size();
		for (int i = have; i < BOX_GUARDS; i++) {
			PathfinderMob guard = fighter(level, ladder, camp, at, at, 6);
			if (guard != null) {
				guard.addTag(GUARD_TAG);
			}
		}
	}

	/** One of {@code ladder}'s fighters for camp {@code camp}, by {@code center}, kept within {@code radius} of {@code home}; null if none could be had. */
	static @Nullable PathfinderMob fighter(ServerLevel level, String ladder, Faction camp, BlockPos center, BlockPos home, int radius) {
		Rivals.Side side = Rivals.side(ladder);
		RandomSource random = level.getRandom();
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
		if (side == Rivals.Side.ILLAGER) {
			return Illagers.spawn(level, camp, Illagers.VINDICATOR, at, home, radius, false) instanceof PathfinderMob p ? p : null;
		}
		if (!side.camps) {
			return null;
		}
		int role = switch (side) {
			case ORC -> Orcs.GRUNT;
			case GOBLIN -> Goblins.GOBLIN;
			case PIRATE -> Pirates.DECKHAND;
			default -> Folk.BARBARIAN;
		};
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		folk.setup(role, camp, home, radius);
		Rivals.gear(folk, 1, side);
		level.addFreshEntity(folk);
		PathfinderMob mob = McaCompat.raider(level, folk);
		return mob == null ? folk : mob;
	}

	/** A side that isn't a tribe and holds enough against {@code player} sends a few after them when they're in its country (e3). */
	private static void hunt(ServerLevel level, Sides s, String ladder, Book b, ServerPlayer player, long today) {
		if (Rivals.tribe(ladder) || b.grudge.getOrDefault(player.getUUID(), 0) < HUNT_AT || today - b.hunted < HUNT_DAYS || b.coinCamp < 0) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, b.coinCamp);
		if (camp == null || Raids.horizontal(camp.seat(), player.blockPosition()) > 240.0 * 240.0 || holdsBack(level, ladder)) {
			return;
		}
		double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
		BlockPos from = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			player.blockPosition().offset((int)(Math.cos(angle) * 40.0), 0, (int)(Math.sin(angle) * 40.0)));
		if (!level.isLoaded(from)) {
			return;
		}
		b.hunted = today;
		s.setDirty();
		for (int i = 0; i < HUNTERS; i++) {
			PathfinderMob hunter = fighter(level, ladder, camp, from, player.blockPosition(), 48);
			if (hunter != null) {
				hunter.addTag(HUNT_TAG);
				Comrades.aim(hunter, player);
			}
		}
	}

	// ---- saving ------------------------------------------------------------------------------------------------------------

	private CompoundTag toNbt() {
		CompoundTag out = new CompoundTag();
		out.putLong("day", day);
		CompoundTag all = new CompoundTag();
		books.forEach((ladder, b) -> {
			CompoundTag t = new CompoundTag();
			t.putIntArray("n", new int[] {b.coinCamp, b.storeCamp, b.coin, b.stores, b.run});
			t.putLongArray("t", new long[] {b.beaten, b.cartDay, b.guardDay, b.hunted, b.coinAt == null ? Long.MIN_VALUE : b.coinAt.asLong(),
				b.storeAt == null ? Long.MIN_VALUE : b.storeAt.asLong()});
			if (!b.grudge.isEmpty()) {
				CompoundTag g = new CompoundTag();
				b.grudge.forEach((who, pts) -> g.putInt(who.toString(), pts));
				t.put("grudge", g);
			}
			all.put(ladder, t);
		});
		out.put("books", all);
		CompoundTag st = new CompoundTag();
		standings.forEach(st::putInt);
		out.put("standings", st);
		CompoundTag ws = new CompoundTag();
		wars.forEach((k, w) -> ws.put(k, w.toNbt()));
		out.put("wars", ws);
		return out;
	}

	private static Sides fromNbt(CompoundTag in) {
		Sides s = new Sides();
		s.day = in.getLongOr("day", -1L);
		CompoundTag all = in.getCompoundOrEmpty("books");
		for (String ladder : all.keySet()) {
			CompoundTag t = all.getCompoundOrEmpty(ladder);
			int[] n = java.util.Arrays.copyOf(t.getIntArray("n").orElse(new int[] {-1, -1, COIN_START, STORES_START, -1}), 5);
			long[] l = java.util.Arrays.copyOf(t.getLongArray("t").orElse(new long[] {-1L, -100L, -100L, -100L, Long.MIN_VALUE, Long.MIN_VALUE}), 6);
			Book b = new Book();
			b.coinCamp = n[0];
			b.storeCamp = n[1];
			b.coin = n[2];
			b.stores = n[3];
			b.run = n[4];
			b.beaten = l[0];
			b.cartDay = l[1];
			b.guardDay = l[2];
			b.hunted = l[3];
			b.coinAt = l[4] == Long.MIN_VALUE ? null : BlockPos.of(l[4]);
			b.storeAt = l[5] == Long.MIN_VALUE ? null : BlockPos.of(l[5]);
			CompoundTag g = t.getCompoundOrEmpty("grudge");
			for (String who : g.keySet()) {
				try {
					b.grudge.put(UUID.fromString(who), g.getIntOr(who, 0));
				} catch (IllegalArgumentException bad) {
					// (not a player's id: dropped)
				}
			}
			s.books.put(ladder, b);
		}
		CompoundTag st = in.getCompoundOrEmpty("standings");
		for (String k : st.keySet()) {
			s.standings.put(k, st.getIntOr(k, 0));
		}
		CompoundTag ws = in.getCompoundOrEmpty("wars");
		for (String k : ws.keySet()) {
			SideWars.War w = SideWars.War.fromNbt(ws.getCompoundOrEmpty(k));
			if (w != null) {
				s.wars.put(k, w);
			}
		}
		return s;
	}

	/** The book as it would be saved, for the game tests. */
	static Codec<Sides> codec() {
		return CODEC;
	}
}
