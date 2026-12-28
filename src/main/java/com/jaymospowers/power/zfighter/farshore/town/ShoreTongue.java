package com.jaymospowers.power.zfighter.farshore.town;

import com.google.gson.stream.JsonReader;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.People;
import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.Who;
import com.mojang.serialization.Codec;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;

/**
 * The three tongues of the survivors (Andy: people "that speak differing languages from one another", "the npcs should be unable to
 * understand each other either", "and they can learn like you would too"). What one of them says is shown with every word you don't know yet
 * in their own tongue: the same word is always the same, the short plain ones come first, and names are names. You learn by being spoken to
 * and by listening; each of them learns yours from you, and one another's from one another ({@link ShoreChatter}), and whichever of you
 * knows more of the other's tongue is how much gets across.
 */
public final class ShoreTongue {
	/** This many words heard is all of a tongue. */
	static final int FULL = 600;
	/** The same thing said again the same day teaches this share of what it did; and they pick up this share of what you do. */
	private static final int AGAIN = 4, THEIRS = 2;
	private static final long DAY = 24000L;
	static final String KEY = "talk.jaymospowers.shore.", YOURS = "you";

	/** On a player: how many words of each people's tongue they've heard. */
	public static final AttachmentType<Map<String, Integer>> HEARD = AttachmentRegistry.create(JaymosPowers.id("shore_tongues"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On the Overworld: how many words each of them has of each tongue that isn't theirs, and of yours ("SMITH.0.veth", "SMITH.0.you"). */
	public static final AttachmentType<Map<String, Integer>> THEY_KNOW = AttachmentRegistry.create(JaymosPowers.id("shore_folk_tongues"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z']*");
	/** Names, which are the same in any tongue. */
	private static final Set<String> NAMES = Set.of("orr", "orrish", "veth", "vethis", "sarn", "lastlight", "halfday", "fathom", "twain", "cullet", "longbone", "works", "farwatch", "oskar", "vesna",
		"brannock", "odda", "tansy", "skerry", "ilvane", "merrin", "slackwater", "overway", "rodfield", "ribstead");
	/** What each tongue is made of: how its beats begin, their middles, and how they end. */
	private static final String[][][] SOUNDS = {
		{{"m", "h", "br", "w", "d", "l", "th", "b", "g", "n"}, {"u", "o", "a", "oo", "e", "ow"}, {"n", "m", "ll", "rn", "dd", "", "", "ck"}},
		{{"v", "s", "z", "el", "ith", "c", "l", "r", "x", "is"}, {"e", "i", "ae", "ia", "y", "e"}, {"th", "s", "l", "n", "", "", "r", "sh"}},
		{{"sk", "t", "k", "hr", "j", "st", "g", "br", "h", "v"}, {"a", "aa", "e", "i", "o", "a"}, {"rk", "sk", "t", "g", "l", "", "", "nd"}}};

	/** What was said to whom today, so saying it again teaches less. */
	private static final Map<UUID, Map<String, Long>> SAID = new HashMap<>();
	private static volatile Map<String, String> words;

	private ShoreTongue() {
	}

	static void init() {
		// (the lang file is long: read before anyone needs it, off the server's own thread)
		ServerLifecycleEvents.SERVER_STARTED.register(server -> Util.backgroundExecutor().execute(ShoreTongue::words));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SAID.clear());
	}

	// ---------------------------------------------------------------- who knows how much

	/** How much of {@code people}'s tongue {@code player} has, 0 to 1. */
	public static double knows(ServerPlayer player, People people) {
		return Math.min(1.0, player.getAttachedOrElse(HEARD, Map.of()).getOrDefault(people.key(), 0) / (double) FULL);
	}

	/** How much {@code who} (whoever has the place now) has of a tongue: a people's key, or {@link #YOURS}. */
	static double knows(MinecraftServer server, Who who, String tongue) {
		return who == Who.BETWEEN || tongue.equals(who.people.key()) ? 1.0
			: Math.min(1.0, server.overworld().getAttachedOrElse(THEY_KNOW, Map.of()).getOrDefault(key(server, who, tongue), 0) / (double) FULL);
	}

	/** How much gets across between {@code player} and {@code who}: by whichever of them has more of the other's tongue, or all of it with somebody there to say it over. */
	static double across(ServerPlayer player, Who who) {
		if (ShoreFolk.interprets(player)) {
			return 1.0;
		}
		return Math.max(knows(player, who.people), knows(player.level().getServer(), who, YOURS));
	}

	private static String key(MinecraftServer server, Who who, String tongue) {
		return who.name() + "." + ShoreFolk.before(server, who) + "." + tongue;
	}

	/** {@code who} picks up {@code many} words of a tongue. */
	static void teach(MinecraftServer server, Who who, String tongue, int many) {
		if (who == Who.BETWEEN || tongue.equals(who.people.key()) || many <= 0) {
			return;
		}
		Map<String, Integer> all = new HashMap<>(server.overworld().getAttachedOrElse(THEY_KNOW, Map.of()));
		all.merge(key(server, who, tongue), many, (a, b) -> Math.min(FULL, a + b));
		server.overworld().setAttached(THEY_KNOW, Map.copyOf(all));
	}

	/** {@code player} picks up {@code many} words of {@code people}'s, and is told when a good part of it has come. */
	static void teach(ServerPlayer player, People people, int many) {
		if (many <= 0) {
			return;
		}
		Map<String, Integer> all = new HashMap<>(player.getAttachedOrElse(HEARD, Map.of()));
		int was = all.getOrDefault(people.key(), 0), now = Math.min(FULL, was + many);
		if (now == was) {
			return;
		}
		all.put(people.key(), now);
		player.setAttached(HEARD, Map.copyOf(all));
		int step = now * 4 / FULL;
		if (step > was * 4 / FULL) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.shore.tongue." + step, Component.translatable("message.jaymospowers.shore.tongue." + people.key())).withStyle(ChatFormatting.GOLD));
		}
	}

	// ---------------------------------------------------------------- what's heard

	/** What {@code player} makes of {@code said}, which {@code who} says to them; both of them have a little more of the other's tongue for it. */
	static Component hear(ServerPlayer player, Who who, Component said) {
		if (who == Who.BETWEEN) {
			return said;
		}
		Component heard = garble(said, who.people, across(player, who));
		int many = learns(player, said);
		teach(player, who.people, many);
		teach(player.level().getServer(), who, YOURS, many / THEIRS);
		return heard;
	}

	/** The same, of something not said to them, but near them: they pick up less. */
	static Component overhear(ServerPlayer player, Who who, Component said) {
		if (who == Who.BETWEEN) {
			return said;
		}
		Component heard = garble(said, who.people, across(player, who));
		teach(player, who.people, learns(player, said) / 2);
		return heard;
	}

	/** How many words there are to learn from in {@code said}, for somebody who may have heard it already today. */
	private static int learns(ServerPlayer player, Component said) {
		String key = said.getContents() instanceof TranslatableContents t ? t.getKey() : said.getString();
		int many = 0;
		for (Matcher m = WORD.matcher(text(said)); m.find(); ) {
			many++;
		}
		long today = player.level().getServer().overworld().getGameTime() / DAY;
		Long last = SAID.computeIfAbsent(player.getUUID(), u -> new HashMap<>()).put(key, today);
		return last != null && last == today ? many / AGAIN : many;
	}

	/** {@code said} with the words somebody who knows {@code share} of {@code people}'s tongue wouldn't have, in that tongue. */
	static Component garble(Component said, People people, double share) {
		if (share >= 1.0) {
			return said;
		}
		Object[] args = said.getContents() instanceof TranslatableContents t ? t.getArgs() : new Object[0];
		String text = text(said);
		MutableComponent out = Component.empty();
		int next = 0, from = 0;
		// (what's put into a line, like a price or a world's name, is left as it is)
		for (int hole; (hole = text.indexOf("%s", from)) >= 0; from = hole + 2) {
			run(out, text.substring(from, hole), people, share);
			if (next < args.length) {
				out.append(args[next] instanceof Component c ? c : Component.literal(String.valueOf(args[next])));
			}
			next++;
		}
		run(out, text.substring(from), people, share);
		return out;
	}

	private static void run(MutableComponent out, String text, People people, double share) {
		StringBuilder known = new StringBuilder(), strange = new StringBuilder();
		Matcher m = WORD.matcher(text);
		int at = 0;
		while (m.find()) {
			String between = text.substring(at, m.start()), word = m.group();
			at = m.end();
			if (has(word, share)) {
				if (strange.length() > 0) {
					out.append(Component.literal(strange.toString()).withStyle(ChatFormatting.ITALIC));
					strange.setLength(0);
				}
				known.append(between).append(word);
			} else {
				(known.length() > 0 || strange.length() == 0 ? known : strange).append(between);
				if (known.length() > 0) {
					out.append(Component.literal(known.toString()));
					known.setLength(0);
				}
				strange.append(foreign(word, people));
			}
		}
		if (strange.length() > 0) {
			out.append(Component.literal(strange.toString()).withStyle(ChatFormatting.ITALIC));
		}
		known.append(text.substring(at));
		if (known.length() > 0) {
			out.append(Component.literal(known.toString()));
		}
	}

	/** Whether somebody who has {@code share} of a tongue has {@code word}: the short ones come first, and otherwise it's luck, but always the same luck. */
	static boolean has(String word, double share) {
		String plain = word.toLowerCase(Locale.ROOT);
		if (NAMES.contains(plain) || NAMES.contains(plain.replaceFirst("'s?$", ""))) {
			return true;
		}
		double rank = 0.7 * roll(plain, 11) + 0.3 * Math.min(1.0, plain.length() / 9.0);
		return share > 0.0 && rank < share;
	}

	/** {@code word} in {@code people}'s tongue. */
	static String foreign(String word, People people) {
		String plain = word.toLowerCase(Locale.ROOT);
		String[][] sounds = SOUNDS[people.ordinal()];
		StringBuilder out = new StringBuilder();
		int beats = Math.clamp(Math.round(plain.length() / 3.0F), 1, 4);
		for (int i = 0; i < beats; i++) {
			for (int part = 0; part < 3; part++) {
				// (only the last beat has a hard end)
				if (part < 2 || i == beats - 1) {
					out.append(sounds[part][(int) (roll(plain, people.ordinal() * 100 + i * 3 + part) * sounds[part].length)]);
				}
			}
		}
		if (Character.isUpperCase(word.charAt(0))) {
			out.setCharAt(0, Character.toUpperCase(out.charAt(0)));
		}
		return out.toString();
	}

	private static double roll(String word, int salt) {
		int h = word.hashCode() * 31 + salt * 0x5BD1E995;
		h = (h ^ h >>> 15) * 0x2C1B3C6D;
		h = (h ^ h >>> 12) * 0x297A2D39;
		return ((h ^ h >>> 15) >>> 8) / (double) (1 << 24);
	}

	// ---------------------------------------------------------------- the words themselves

	/** {@code said} as it's written, its holes ("%s") left in it. */
	static String text(Component said) {
		if (said.getContents() instanceof TranslatableContents t) {
			return words().getOrDefault(t.getKey(), t.getKey());
		}
		return said.getString();
	}

	/** Everything these people say, by its key (read once, from the built {@code en_us.json}). */
	static Map<String, String> words() {
		Map<String, String> all = words;
		if (all != null) {
			return all;
		}
		all = new HashMap<>();
		try (InputStream in = ShoreTongue.class.getResourceAsStream("/assets/jaymospowers/lang/en_us.json")) {
			if (in != null) {
				JsonReader reader = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				reader.beginObject();
				while (reader.hasNext()) {
					String name = reader.nextName();
					if (name.startsWith(KEY)) {
						all.put(name, reader.nextString());
					} else {
						reader.skipValue();
					}
				}
			}
		} catch (Exception e) {
			JaymosPowers.LOGGER.warn("Couldn't read what the Far Shore's people say", e);
		}
		words = Map.copyOf(all);
		return words;
	}
}
