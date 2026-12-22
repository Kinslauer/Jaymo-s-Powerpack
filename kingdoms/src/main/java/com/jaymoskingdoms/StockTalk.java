package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy's dialogue review (2026-12-21): the pack's own words for MCA's stock talk (hellos, chats, jokes, stories, hugs, gifts,
 * courting, family, trades, chores, cries, news of places). MCA sends a topic ({@code dialogue.main.morning}) and each player's own game picks one of its lines,
 * so the server never knows what was said. Here the server picks one of ours ({@code mixin/mca/McaStockTalkMixin}), so "Is
 * that so?" can follow it ({@link GoOn}). A topic we have no line for stays MCA's.
 *
 * <p>Lines are {@code talk_stock.jaymoskingdoms.<who>.<topic>.<voice>.<n>} ({@code stock-talk.json}), n from 0 with no gaps.
 * {@code <who>} is left out, or is who they are to you or in themselves ({@code child}, {@code spouse}, {@code childp} for your
 * own child, {@code farmer}), after {@code male.} or {@code female.} where they call you Da or Mam. {@code <voice>} is
 * {@link #ANYONE} where all of them talk alike (a divorce, an adoption), else one of five that MCA's personalities share ({@link #voice}).
 */
public final class StockTalk {
	public static final String PREFIX = "talk_stock.jaymoskingdoms.";
	/** The one voice of a topic that everyone, or everyone of a trade, an age or your own family, talks of alike. */
	static final String ANYONE = "a";
	private static final String MAIN = "dialogue.main";
	/** MCA's names for those who are family to the player. */
	private static final Set<String> FAMILY = Set.of("spouse", "toddlerp", "childp", "teenp", "adultp");
	/** How many of the last lines a player heard aren't said to them again while there's another to say. */
	private static final int REMEMBERED = 24;

	/** Player → the stock lines last said to them, oldest first. */
	private static final Map<UUID, Deque<String>> SAID = new HashMap<>();

	private StockTalk() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SAID.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SAID.remove(handler.player.getUUID()));
	}

	/**
	 * Our line for MCA's {@code topic}, or null if we have none.
	 *
	 * @param types what they are to {@code player}, nearest first ({@code childp}, then {@code child}), as MCA falls back
	 * @param trade their profession's name; null for a child
	 * @param personality MCA's name for their personality
	 */
	public static @Nullable String line(ServerPlayer player, RandomSource random, String topic, List<String> types, @Nullable String trade, String personality) {
		String set = set(player, random, topic, types, trade, voice(personality));
		if (set == null) {
			return null;
		}
		List<String> all = new ArrayList<>();
		for (int n = 0; Language.getInstance().has(set + n); n++) {
			all.add(set + n);
		}
		Deque<String> said = SAID.getOrDefault(player.getUUID(), new ArrayDeque<>());
		List<String> fresh = new ArrayList<>(all);
		fresh.removeAll(said);
		if (fresh.isEmpty()) {
			// (all heard lately: any but the last one said of them)
			fresh.addAll(all);
			for (var it = said.descendingIterator(); it.hasNext() && all.size() > 1; ) {
				if (fresh.remove(it.next())) {
					break;
				}
			}
		}
		return fresh.get(random.nextInt(fresh.size()));
	}

	/** {@code who} said our line {@code line} to {@code player}: "Is that so?" is about it now, and it isn't said to them again for a while. */
	public static void said(LivingEntity who, ServerPlayer player, Component line) {
		String key = line.getContents() instanceof TranslatableContents t ? t.getKey() : "";
		if (!key.startsWith(PREFIX)) {
			return;
		}
		GoOn.opened(who, player, line);
		Deque<String> said = SAID.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		said.remove(key);
		said.addLast(key);
		if (said.size() > REMEMBERED) {
			said.removeFirst();
		}
	}

	/** The set of lines (its key up to the number) for {@code topic}: family's first, then half the time their trade's, then their age's, then anyone's. */
	private static @Nullable String set(ServerPlayer player, RandomSource random, String topic, List<String> types, @Nullable String trade, String voice) {
		for (String type : types) {
			if (!FAMILY.contains(type)) {
				continue;
			}
			String own = whose(player, type, topic);
			// (family have hellos of their own, but none for the hour: half the time they give one of those for it)
			if (own == null && topic.startsWith(MAIN + ".") && random.nextBoolean()) {
				own = whose(player, type, MAIN);
			}
			if (own != null) {
				return own;
			}
		}
		if (trade != null && random.nextBoolean()) {
			String own = whose(player, trade, topic);
			if (own != null) {
				return own;
			}
		}
		for (String type : types) {
			String own = whose(player, type, topic);
			if (own != null) {
				return own;
			}
		}
		String all = has(topic + "." + ANYONE + ".");
		return all != null ? all : has(topic + "." + voice + ".");
	}

	/** The lines of {@code who} for {@code topic}, by what they call the player if it turns on that. */
	private static @Nullable String whose(ServerPlayer player, String who, String topic) {
		String set = has(who + "." + topic + "." + ANYONE + ".");
		if (set == null && topic.endsWith(".failed")) {
			// (MCA asks for a joke's "failed" and names some of those lines "fail")
			set = has(who + "." + topic.substring(0, topic.length() - 2) + "." + ANYONE + ".");
		}
		if (set == null) {
			String sex = McaCompat.playerGender(player);
			set = sex == null ? null : has(("he".equals(sex) ? "male." : "female.") + who + "." + topic + "." + ANYONE + ".");
		}
		return set;
	}

	private static @Nullable String has(String set) {
		return Language.getInstance().has(PREFIX + set + 0) ? PREFIX + set : null;
	}

	/** Which of the five voices one of MCA's {@code personality} talks in: easy, warm, sharp, quiet or odd. */
	private static String voice(String personality) {
		return switch (personality) {
			case "playful", "flirty" -> "w";
			case "crabby", "greedy" -> "s";
			case "introverted", "sensitive", "gloomy" -> "q";
			case "odd" -> "o";
			default -> "e";
		};
	}

	/** MCA's topic ({@code interaction.relationship.fail.married}, after who says it if that matters) for our line {@code key}; any other key as it is. */
	static String topic(String key) {
		return key.startsWith(PREFIX) ? key.substring(PREFIX.length()).replaceFirst("\\.[a-z]\\.\\d+$", "") : key;
	}
}
