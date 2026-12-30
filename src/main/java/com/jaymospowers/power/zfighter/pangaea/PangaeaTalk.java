package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.farwatch.OskarsWay;
import com.jaymospowers.power.zfighter.pangaea.PangaeaHolds.Hold;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Talking to the people of the joined land's pieces ({@link PangaeaHolds}): where they came from, what they lost, who comes over the border at them. */
public final class PangaeaTalk {
	private static final String KEY = "talk.jaymospowers.pangaea.";
	private static final int LINES = 3, OWN = 2, COLOR = 0xFFE0D0B0;
	/** What a lord gives for each raider put down for them, and the most at once (emeralds). */
	private static final int EACH = 3, MOST = 24;
	/** What a lord can be moved by, and how many raiders put down for them are worth more than any of it. */
	private static final String[] REASONS = {"truth", "duty", "hope"};
	private static final int STOOD = 5;

	private PangaeaTalk() {
	}

	private static Component line(LivingEntity npc, String what, int lines, Object... args) {
		return Component.translatable(KEY + what + "." + npc.getRandom().nextInt(lines), args);
	}

	/** One of them says something out loud. */
	static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, line(mob, what, LINES), COLOR, 40.0);
	}

	/** {@code player} talks to {@code npc}. False if they aren't one of a hold's. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (DeadMansBargain.talk(player, npc)) {
			return true;
		}
		Hold hold = PangaeaHolds.of(npc);
		if (hold == null) {
			return false;
		}
		if (hold.world() == World.WROTH) {
			wroth(player, npc);
			return true;
		}
		menu(player, npc, first(npc, hold));
		return true;
	}

	private static Component first(LivingEntity npc, Hold hold) {
		Component word = DeadMansBargain.word(npc, hold);
		if (word != null) {
			return word;
		}
		if (PangaeaHolds.lord(npc)) {
			return line(npc, "lord.first", LINES, PangaeaHolds.name(hold.world()));
		}
		return line(npc, "folk." + hold.world().name().toLowerCase(Locale.ROOT), OWN);
	}

	static void menu(ServerPlayer player, LivingEntity npc, Component words) {
		Hold hold = PangaeaHolds.of(npc);
		if (hold == null || !npc.isAlive()) {
			return;
		}
		boolean lord = PangaeaHolds.lord(npc);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ask(player, npc, "place", () -> line(npc, "place", LINES)));
		options.add(ask(player, npc, "before", () -> line(npc, lord ? "lord.before" : "before", LINES)));
		options.add(ask(player, npc, "raids", () -> hold.dead() ? line(npc, "raids.leaderless", LINES)
			: hold.under().isEmpty() ? hold.world().half() ? line(npc, "raids." + hold.world().name().toLowerCase(Locale.ROOT), OWN) : line(npc, "raids", LINES) : line(npc, "raids.under", LINES, PangaeaHolds.name(World.valueOf(hold.under())))));
		if (lord && OskarsWay.asking(player.level().getServer(), hold.world().name())) {
			options.addFirst(ZFighterNpcs.Option.of(KEY + "opt.way", true, () -> way(player, npc)));
		}
		int owed = hold.standing().getOrDefault(player.getStringUUID(), 0);
		if (lord && owed > 0) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.owed", true, () -> owed(player, npc)));
		}
		if (lord) {
			options.addAll(0, DeadMansBargain.options(player, npc, hold));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static ZFighterNpcs.Option ask(ServerPlayer player, LivingEntity npc, String what, java.util.function.Supplier<Component> words) {
		return ZFighterNpcs.Option.of(KEY + "opt." + what, true, () -> menu(player, npc, words.get()));
	}

	// ---------------------------------------------------------------- whether it should all go back ({@code farwatch.OskarsWay})

	/**
	 * A lord is asked for their word that the lands should go back. One who's under another can't give it. Whoever has stood on their wall
	 * enough gets it for that. Anybody else has to answer what they ask, and what moves one doesn't move the next; get it wrong and they
	 * won't hear of it again till tomorrow.
	 */
	private static void way(ServerPlayer player, LivingEntity npc) {
		Hold hold = PangaeaHolds.of(npc);
		var server = player.level().getServer();
		if (hold == null || !npc.isAlive() || !OskarsWay.asking(server, hold.world().name())) {
			return;
		}
		if (!hold.under().isEmpty()) {
			menu(player, npc, Component.translatable(KEY + "way.under", PangaeaHolds.name(World.valueOf(hold.under()))));
			return;
		}
		if (hold.standing().getOrDefault(PangaeaHolds.EVER + player.getStringUUID(), 0) >= STOOD) {
			agrees(player, npc, hold, "way.stood");
			return;
		}
		if (OskarsWay.cross(server, hold.key())) {
			menu(player, npc, Component.translatable(KEY + "way.cross"));
			return;
		}
		// (their own world is still there to go home to, or it isn't)
		String home = hold.world() == World.NETHER || hold.world() == World.AETHER ? "home" : "gone";
		int moved = Math.floorMod((hold.key() + hold.lord()).hashCode(), REASONS.length);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (int i = 0; i < REASONS.length; i++) {
			int said = i;
			options.add(ZFighterNpcs.Option.of(KEY + "way." + home + ".say." + REASONS[i], true, () -> {
				if (!npc.isAlive() || !OskarsWay.asking(server, hold.world().name())) {
					return;
				}
				if (said == moved) {
					agrees(player, npc, hold, "way.yes." + REASONS[moved]);
				} else {
					OskarsWay.crossed(server, hold.key());
					menu(player, npc, Component.translatable(KEY + "way.no." + REASONS[moved]));
				}
			}));
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "way." + home + "." + REASONS[moved]), options);
	}

	private static void agrees(ServerPlayer player, LivingEntity npc, Hold hold, String words) {
		OskarsWay.agreed(player.level().getServer(), hold.world().name());
		menu(player, npc, Component.translatable(KEY + words));
	}

	/** The lord pays for the raiders {@code player} put down. */
	private static void owed(ServerPlayer player, LivingEntity npc) {
		Hold hold = PangaeaHolds.of(npc);
		int owed = hold == null ? 0 : hold.standing().getOrDefault(player.getStringUUID(), 0);
		if (owed <= 0 || !(npc.level() instanceof ServerLevel level)) {
			return;
		}
		PangaeaHolds.put(level, hold.stands(player.getUUID(), -owed));
		player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, Math.min(MOST, owed * EACH)), Prediction.SERVER_ONLY);
		menu(player, npc, line(npc, "owed", LINES));
	}

	/** One of the Wroth, who's nearly got the way of it. Whatever they're asked, it comes out a little wrong. */
	private static void wroth(ServerPlayer player, LivingEntity npc) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String what : new String[] {"place", "before", "raids"}) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt." + what, true, () -> {
				if (npc.isAlive()) {
					ZFighterNpcs.ask(player, npc, line(npc, "wroth." + what, LINES), List.of());
				}
			}));
		}
		ZFighterNpcs.ask(player, npc, line(npc, "wroth.first", 5), options);
	}
}
