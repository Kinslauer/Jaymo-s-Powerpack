package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The road along the Fall Line. The border's shut, so each side is short of what the other has: a crate bought on one side sells for a good
 * deal more on the other, if it gets there ({@link #cross}). One gifted robber has the crossroads; the east pays more for them alive than
 * dead, and the free town would take them in. And whoever has killed somebody with no gift is come for by the west's hunters.
 */
public final class SparedRoad {
	// ---- tuning ----
	/** What a crate costs where it's from and fetches where it isn't (in the coins of the land), and how many a day anybody's sold. */
	static final int COST = 6, FETCHES = 16, A_DAY = 3;
	/** How likely somebody's waiting when you come over the line with one, and how many of them. */
	private static final float ROBBED = 0.55F;
	private static final int ROBBERS = 2;
	/** What the robber's worth to the east, alive and dead. */
	static final int ALIVE = 40, DEAD = 12;
	/** Under this much of their health they give up. */
	static final float GIVES_UP = 0.35F;
	/** How long they wait to be told what happens next, and how long before the road's got a robber again (ticks). */
	private static final int WAITS = 1200;
	private static final long AGAIN = 72000L;
	/** The west's hunters: how far off a town they come from (blocks), how many, how far from the free town you must be and the wait between (ticks). */
	private static final double OFF = 26.0, CLEAR = 100.0;
	private static final int HUNTERS = 3;
	private static final long HUNTS = 4800L;

	private static final String DAY = "crates_day", SOLD = "crates", CROSSED = "robbed_day", HUNTED = "hunters_at", KILLED = "robber_dead";
	static final String ROBBER = "robber";

	public static Item EAST_CRATE, WEST_CRATE;

	/** Which side of the line each was on when they were last looked at. */
	private static final Map<UUID, Side> WAS = new HashMap<>();
	/** The robber's given up: to whom, when, and whether they're walking along with them. */
	private static @Nullable UUID yielded;
	private static long since;
	private static boolean walks;

	private SparedRoad() {
	}

	static void register() {
		EAST_CRATE = crate("spared_east_crate");
		WEST_CRATE = crate("spared_west_crate");
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(EAST_CRATE);
			output.accept(WEST_CRATE);
		});
	}

	private static Item crate(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
	}

	static void clear() {
		WAS.clear();
		yielded = null;
		walks = false;
	}

	// ---------------------------------------------------------------- goods

	static Item crate(Side from) {
		return from == Side.EAST ? EAST_CRATE : WEST_CRATE;
	}

	static boolean carries(ServerPlayer player) {
		return player.getInventory().contains(s -> s.is(EAST_CRATE) || s.is(WEST_CRATE));
	}

	/** Takes one of {@code what} off {@code player}. */
	static boolean take(ServerPlayer player, Item what) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(what)) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	/** How many more crates {@code player} can have today. */
	static int left(ServerLevel level, Standing now) {
		return now.rest().getLongOr(DAY, -1L) == SparedLaw.day(level) ? Math.max(0, A_DAY - now.rest().getIntOr(SOLD, 0)) : A_DAY;
	}

	/** {@code player} buys one of {@code side}'s crates. False if they've had enough of them or haven't the money. */
	static boolean buy(ServerLevel level, ServerPlayer player, Side side) {
		Standing now = SparedBook.of(player);
		int left = left(level, now);
		if (left == 0 || !Money.charge(player, Money.worth(COST))) {
			return false;
		}
		now.rest().putLong(DAY, SparedLaw.day(level));
		now.rest().putInt(SOLD, A_DAY - left + 1);
		now.save(player);
		ItemStack crate = new ItemStack(crate(side));
		if (!player.getInventory().add(crate)) {
			player.drop(crate, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		return true;
	}

	/** {@code side}'s trader takes every crate of the other side's that {@code player} has. How many that was. */
	static int sell(ServerPlayer player, Side side) {
		int n = 0;
		while (take(player, crate(side == Side.EAST ? Side.WEST : Side.EAST))) {
			n++;
		}
		if (n > 0) {
			Money.pay(player, Money.worth(FETCHES * n));
		}
		return n;
	}

	// ---------------------------------------------------------------- who's waiting on it

	static void tick(ServerLevel level, Country land) {
		long time = level.getGameTime();
		if (time % 20L != 11L) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Side side = SparedPlan.side(player.getX(), player.getZ()), was = WAS.put(player.getUUID(), side);
			if (was != null && was != side && carries(player)) {
				cross(level, player);
			}
			hunters(level, land, player, time);
		}
		if (yielded != null) {
			PathfinderMob robber = SparedFolk.about(ROBBER);
			ServerPlayer to = level.getServer().getPlayerList().getPlayer(yielded);
			if (robber == null || to == null || to.level() != level || robber.distanceToSqr(to) > 70.0 * 70.0 || !walks && time - since > WAITS) {
				gone(level, time);
			}
		}
	}

	/** {@code player} has come over the line with a crate: once a day there may be somebody waiting. */
	private static void cross(ServerLevel level, ServerPlayer player) {
		Standing now = SparedBook.of(player);
		long day = SparedLaw.day(level);
		if (now.rest().getLongOr(CROSSED, -1L) == day) {
			return;
		}
		now.rest().putLong(CROSSED, day);
		now.save(player);
		if (level.getRandom().nextFloat() < ROBBED) {
			band(level, player, Role.BANDIT, ROBBERS, 16.0);
		}
	}

	private static void hunters(ServerLevel level, Country land, ServerPlayer player, long time) {
		Standing now = SparedBook.of(player);
		if (!now.hunted || time - now.rest().getLongOr(HUNTED, -HUNTS) < HUNTS) {
			return;
		}
		BlockPos town = land.at(Place.TOWN);
		if (Math.hypot(player.getX() - town.getX(), player.getZ() - town.getZ()) > CLEAR && !SparedGate.inside(land, player.getX(), player.getZ()) && band(level, player, Role.HUNTER, HUNTERS, OFF) > 0) {
			now.rest().putLong(HUNTED, time);
			now.save(player);
		}
	}

	/** {@code n} of {@code role} come for {@code player} from {@code off} blocks away. How many there was room for. */
	private static int band(ServerLevel level, ServerPlayer player, Role role, int n, double off) {
		int came = 0;
		double way = level.getRandom().nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < n * 4 && came < n; i++) {
			double turn = way + (i % 2 == 0 ? 1 : -1) * i * 0.13;
			BlockPos at = SparedFolk.top(level, player.getX() + Math.cos(turn) * off, player.getZ() + Math.sin(turn) * off);
			if (at != null && Math.abs(at.getY() - player.getY()) < 14.0 && SparedFolk.loose(level, role.name().toLowerCase(java.util.Locale.ROOT) + "_" + player.getStringUUID() + "_" + came, role, at, player)) {
				came++;
			}
		}
		return came;
	}

	/** One of the robbers has got a blow in on somebody with a crate: they have it off them and run. */
	static void snatch(ServerLevel level, ServerPlayer player, PathfinderMob robber, String id) {
		Item had = take(player, EAST_CRATE) ? EAST_CRATE : take(player, WEST_CRATE) ? WEST_CRATE : null;
		if (had != null) {
			robber.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(had));
			SparedFolk.flee(id, level.getGameTime());
			SparedLaw.say(player, "snatched", ChatFormatting.RED);
		}
	}

	// ---------------------------------------------------------------- the one at the crossroads

	/** Whether the robber's given up. */
	static boolean caught() {
		return yielded != null;
	}

	static void yield_(ServerLevel level, LivingEntity robber, ServerPlayer to) {
		yielded = to.getUUID();
		since = level.getGameTime();
		walks = false;
		Speech.say(level, robber, Component.translatable("speech.jaymoskingdoms.spared.yields"), Speech.YELLOW, 24.0);
	}

	/** They'll come along with whoever beat them. */
	static void walk() {
		walks = true;
	}

	/** Whoever the robber's walking along with, or null. */
	static @Nullable ServerPlayer leader(ServerLevel level) {
		return yielded == null || !walks ? null : level.getServer().getPlayerList().getPlayer(yielded);
	}

	/** Whether {@code player} has the robber with them, near {@code at}. */
	static boolean brings(ServerPlayer player, Vec3 at) {
		PathfinderMob robber = SparedFolk.about(ROBBER);
		return walks && player.getUUID().equals(yielded) && robber != null && robber.position().distanceToSqr(at) < 14.0 * 14.0;
	}

	/** The robber's off the road for a while: handed over, let go or got away. */
	static void gone(ServerLevel level, long time) {
		PathfinderMob robber = SparedFolk.about(ROBBER);
		if (robber != null) {
			robber.discard();
		}
		yielded = null;
		walks = false;
		SparedFolk.away(level, ROBBER, time + AGAIN);
	}

	static void killed(ServerLevel level, ServerPlayer player) {
		yielded = null;
		walks = false;
		Standing now = SparedBook.of(player);
		now.rest().putBoolean(KILLED, true);
		now.save(player);
	}

	/** Whether {@code player} has yet to be paid for the robber's death; and paid. */
	static boolean dead(Standing now) {
		return now.rest().getBooleanOr(KILLED, false);
	}

	static void paid(ServerPlayer player, boolean alive) {
		Standing now = SparedBook.of(player);
		now.rest().remove(KILLED);
		now.east++;
		now.save(player);
		Money.pay(player, Money.worth(alive ? ALIVE : DEAD));
	}

	/** The free town takes the robber in. */
	static void taken(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.west += 2;
		now.save(player);
	}
}
