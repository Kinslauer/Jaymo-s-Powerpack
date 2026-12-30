package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The other half of the east's deal: "sign, and the guards leave you be and pay for work, but can call you up, and a list can be stolen".
 * <ul>
 * <li><b>Called up</b>: every few days one of the watch tells a signed one that their name's come up, and there's the road to clear
 * ({@link #call}). Turned down once it's written down; the second time ({@link #PATIENCE}) they're off the list and wanted.</li>
 * <li><b>Stolen</b>: a few days after anybody's signed, the list goes missing ({@link #STOLEN}). Whoever has it sells the names on it, and
 * those names have callers, till one of the callers turns out to have the list itself. The clerk pays for it back; the free town burns it,
 * and then nobody's on it ({@link #burn}).</li>
 * </ul>
 */
final class SparedRoll {
	// ---- tuning ----
	/** Days between one call and the next, and how many can be turned down. */
	private static final int CALLS = 4, PATIENCE = 2;
	/** Asked by one of the watch this near (blocks); and not again for so long if they walk off (ticks). */
	private static final double ASKS = 6.0;
	private static final int WALKED = 1200;
	/** Days after the first name's signed that the list goes; what the clerk pays for it (in the coins of the land). */
	private static final int STOLEN_AFTER = 5, REWARD = 60;
	/** The callers: how many, from how far off (blocks), how long between them (ticks), and how likely one of them has the list. */
	private static final int CALLERS = 2;
	private static final double OFF = 24.0;
	private static final long CALL_AGAIN = 12000L;
	private static final float HAS_IT = 0.45F;

	/** Safe with the clerk; missing; back again; burnt. */
	static final int SAFE = 0, STOLEN = 1, BACK = 2, BURNT = 3;

	private static final String STATE = "roll", SIGNED_DAY = "roll_day", TIMES = "roll_burnt";
	private static final String CALL_DAY = "call_day", REFUSED = "calls_refused", ASKED = "called_at", CALLED_ON = "callers_at", SIGNED_FOR = "signed_for";

	public static Item ROLL;

	private SparedRoll() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("spared_roll"));
		ROLL = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ROLL));
	}

	static int state(ServerLevel level) {
		return SparedBook.read(level).getIntOr(STATE, SAFE);
	}

	/** {@code now} is being put on the list. */
	static void signed(ServerLevel level, Standing now) {
		long day = SparedLaw.day(level);
		now.rest().putLong(CALL_DAY, day + CALLS - 1);
		now.rest().putInt(REFUSED, 0);
		now.rest().putInt(SIGNED_FOR, SparedBook.read(level).getIntOr(TIMES, 0));
		if (!SparedBook.read(level).contains(SIGNED_DAY)) {
			SparedBook.write(level, book -> book.putLong(SIGNED_DAY, day));
		}
	}

	/** Whether {@code now}'s name was on a list that's since been burnt. */
	static boolean gone(ServerLevel level, Standing now) {
		return now.signed && now.rest().getIntOr(SIGNED_FOR, 0) < SparedBook.read(level).getIntOr(TIMES, 0);
	}

	static void tick(ServerLevel level, SparedPlan.Country land) {
		long time = level.getGameTime();
		if (time % 20L != 17L) {
			return;
		}
		long day = SparedLaw.day(level);
		for (ServerPlayer player : level.players()) {
			Standing now = SparedBook.of(player);
			if (!now.signed || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			if (gone(level, now)) {
				now.signed = false;
				now.save(player);
				SparedLaw.say(player, "roll_burnt", ChatFormatting.GREEN);
				continue;
			}
			if (state(level) == SAFE && day - SparedBook.read(level).getLongOr(SIGNED_DAY, day) >= STOLEN_AFTER) {
				SparedBook.write(level, book -> book.putInt(STATE, STOLEN));
				SparedLaw.say(player, "roll_stolen", ChatFormatting.RED);
			}
			if (state(level) == STOLEN && !SparedGate.inside(land, player.getX(), player.getZ()) && level.canSeeSky(player.blockPosition().above())
				&& !player.isCreative() && time - now.rest().getLongOr(CALLED_ON, -CALL_AGAIN) >= CALL_AGAIN) {
				callers(level, player, now, time);
			}
			if (day >= now.rest().getLongOr(CALL_DAY, Long.MAX_VALUE) && now.job.isEmpty() && time - now.rest().getLongOr(ASKED, -WALKED) >= WALKED) {
				call(level, player, now, time);
			}
		}
	}

	/** Somebody's bought {@code player}'s name. One of them may be the one who's selling. */
	private static void callers(ServerLevel level, ServerPlayer player, Standing now, long time) {
		if (SparedRoad.band(level, player, Role.BANDIT, CALLERS, OFF) == 0) {
			return;
		}
		now.rest().putLong(CALLED_ON, time);
		now.save(player);
		SparedLaw.say(player, "roll_sold", ChatFormatting.RED);
		if (level.getRandom().nextFloat() < HAS_IT) {
			PathfinderMob one = SparedFolk.about("bandit_" + player.getStringUUID() + "_0");
			if (one != null) {
				one.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ROLL));
			}
		}
	}

	/** One of the watch who's near tells {@code player} their name's come up. */
	private static void call(ServerLevel level, ServerPlayer player, Standing now, long time) {
		PathfinderMob watch = null;
		for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(ASKS), m -> m.isAlive() && m.getTarget() == null)) {
			Post post = SparedFolk.post(mob);
			if (post != null && (post.role() == Role.GUARD || post.role() == Role.CAPTAIN || post.role() == Role.CLERK) && mob.hasLineOfSight(player)) {
				watch = mob;
				break;
			}
		}
		if (watch == null || SparedParley.truce(level, player)) {
			return;
		}
		now.rest().putLong(ASKED, time);
		now.save(player);
		watch.getNavigation().stop();
		watch.getLookControl().setLookAt(player, 30.0F, 30.0F);
		SparedTalk.called(level, player, watch);
	}

	/** {@code player} goes. */
	static void goes(ServerPlayer player) {
		SparedLaw.take(player, "road");
		Standing now = SparedBook.of(player);
		now.rest().putLong(CALL_DAY, SparedLaw.day(player.level()) + CALLS);
		now.save(player);
	}

	/** They won't. Whether that was once too often. */
	static boolean refuses(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		int times = now.rest().getIntOr(REFUSED, 0) + 1;
		now.rest().putInt(REFUSED, times);
		now.rest().putLong(CALL_DAY, SparedLaw.day(player.level()) + CALLS);
		now.save(player);
		if (times < PATIENCE) {
			return false;
		}
		SparedLaw.strike(player);
		return true;
	}

	/** Whether {@code player} has the list on them. */
	static boolean has(ServerPlayer player) {
		return ROLL != null && player.getInventory().hasAnyMatching(stack -> stack.is(ROLL));
	}

	/** The clerk has it back, and pays for it. */
	static void back(ServerPlayer player) {
		if (SparedRoad.take(player, ROLL)) {
			SparedBook.write(player.level(), book -> book.putInt(STATE, BACK));
			Standing now = SparedBook.of(player);
			now.east += 2;
			now.save(player);
			Money.pay(player, Money.worth(REWARD));
		}
	}

	/** The free town burns it: nobody who's signed till now is on any list. */
	static void burn(ServerPlayer player) {
		if (SparedRoad.take(player, ROLL)) {
			SparedBook.write(player.level(), book -> {
				book.putInt(STATE, BURNT);
				book.putInt(TIMES, book.getIntOr(TIMES, 0) + 1);
			});
			Standing now = SparedBook.of(player);
			now.west += 2;
			now.save(player);
		}
	}
}
