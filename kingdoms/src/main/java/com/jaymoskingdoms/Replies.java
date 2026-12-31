package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.world.animals.Vipers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-27, a guard's "Make sure to watch out for these cursed creepers" on the talk screen): "there should
 * always be an option to address what they say here. either the first on the tree or a button". Whatever a villager
 * opens the talk with (MCA's greetings and time-of-day remarks, or one of ours), the first spoke on the talk wheel answers
 * that line: a warning gets "Seen any about? Where?", a word on the weather gets one back, a question gets answered,
 * a sigh gets asked after. Your words are on the wheel ({@code talkwheel.jaymoskingdoms.jaymoskingdoms_reply.<topic>},
 * worded by your blood or class where a line is written for it), theirs come back in their own voice (personality, as
 * {@link RefusalHints#tone}, or cold for one who is wary of you or bears you ill), and the talk goes back to the wheel ({@link Conversations#again}).
 *
 * <p>Which reply fits is read from the line on the client ({@link #topicOf}): first the topics registered for particular
 * lines ({@link #register}: a feature with lines of its own, say a cry of pain, adds a topic that matches its keys and
 * answers as it likes), then the line's words (monsters, weather, work, sleep, food), then its shape (a question, an
 * {@code *action*}, a greeting), and anything else gets "Is that so?". The topic goes to the server as the MCA answer
 * {@link #ANSWER_PREFIX}{@code <topic>} and is checked against the known topics there.
 */
public final class Replies {
	/** The MCA {@code main} answer for a reply: this, then the topic. */
	public static final String ANSWER_PREFIX = "jaymoskingdoms_reply.";
	/** Built-in topics. */
	public static final String REBUFF = "rebuff", DANGER = "danger", WEATHER = "weather", WORK = "work", REST = "rest", FOOD = "food",
		QUESTION = "question", GESTURE = "gesture", GREET = "greet", ABOUT_YOU = "about_you", GENERAL = "general";
	/**
	 * (Andy's pick l6, 2026-12-18: Elvis asked something in the Southern tongue, and "Answer them" was offered) A line in
	 * a tongue the player can't yet talk in ({@link Languages#FOREIGN_LINE}): the reply is a shrug, and they answer it with
	 * a gesture ({@code talk_reply.jaymoskingdoms.foreign.<tone>}), seen by anyone.
	 */
	public static final String FOREIGN = "foreign";
	/**
	 * (Andy 2026-12-17: "too often will villagers say ... 'it's not much i just like having someone to tell' when [it doesn't]
	 * make sense") Their own answer to a reply: nothing new was said, so the wheel has no reply to it ({@link #topicOf}).
	 */
	public static final String NONE = "none";
	/**
	 * (Andy 2026-12-25, Paulfried's knitted shirt: "I wanted to thank him but i saw no option") A line that gives or offers you
	 * something ("Here, take this", the shirt pressed into your hands): read before the remark about you it also is.
	 */
	public static final String GIFT = "gift";
	/**
	 * (Andy 2026-12-25: "A simply reply like that should always be the first option, a negative simple reply can be the second,
	 * highlighted in red") The two simple replies: {@code yes.<wording>} and {@code no.<wording>}, worded on the client by
	 * what they last said ({@link #wording}), answered here by their tone ({@link #simple}).
	 */
	public static final String YES = "yes", NO = "no";
	/** (Andy 2026-12-25: "I wanted to ask the npc to repeat, but i didnt have the option") Say that again: they repeat their last line. */
	public static final String AGAIN = "again";
	/** How the simple replies are worded for each kind of line they answer (the client picks one, {@link #wording}). */
	public static final String ACK = "ack";
	/** Their answer to the simple replies, by what was answered: a thank-you or a nod; hurt or a shrug. */
	static final int SIMPLE_WAYS = 2;
	/** Asked to say it again this soon after the last time (ticks), a sharp or cold one sighs first. */
	public static final long AGAIN_ROW = 20L * 30;
	/** Hearts off for the negative simple reply; off a proud or hot-headed one. */
	static final int NO_HEARTS = 1, NO_HEARTS_PROUD = 2;
	/** How many ways each topic answered from {@code talk_reply.jaymoskingdoms.<topic>.<tone>.<n>} has (the rest have one, no number). */
	static final Map<String, Integer> WAYS = Map.of(GENERAL, 3, ABOUT_YOU, 3);
	/** A line speaks of you, not of them: "you", "your", "yourself" as words. */
	private static final Predicate<String> OF_YOU = words("you ", "you.", "you,", "you!", "you'", "your", "yourself", "ye ", "yer ");
	/** How far a villager looks for the monster they warned you of (blocks). */
	static final double DANGER_RANGE = 48.0;
	/** Hearts for hearing them out, at most once a day for each of you. */
	static final int LISTEN_HEARTS = 1;
	/** A day, in ticks (for the hearts above). */
	static final long DAY = 24000L;

	/**
	 * A kind of line and how it's answered. {@code keys}: matched against the line's translation key (the one MCA picked,
	 * e.g. {@code guard.dialogue.main.night/4}, else the key sent); {@code words}: against its text in lower case;
	 * {@code answer}: the villager's reply, or null for {@code talk_reply.jaymoskingdoms.<name>.<tone>}.
	 */
	public record Topic(String name, Predicate<String> keys, Predicate<String> words,
		@Nullable BiFunction<ServerPlayer, LivingEntity, Component> answer) {
	}

	private static final List<Topic> TOPICS = new ArrayList<>();
	/** "villager/player" → the day they were last heard out. */
	private static final Map<String, Long> HEARD = new HashMap<>();
	/** The server stopped: who was heard out when doesn't carry into the next world opened (JaymosKingdoms). */
	static void clear() {
		HEARD.clear();
		OFFERS.clear();
		AGAINS.clear();
	}

	/** "villager/player" → when they were last asked to say it again. */
	private static final Map<String, Long> AGAINS = new HashMap<>();

	/** (Andy 2026-12-09, f2) An answer that is an offer: put to the player once the talk has closed ({@link #offer}). */
	private static final Map<UUID, java.util.function.Consumer<ServerPlayer>> OFFERS = new HashMap<>();

	static {
		register(new Topic(FOREIGN, k -> k.equals(Languages.FOREIGN_LINE), w -> false, null));
		register(new Topic(GIFT, k -> k.contains("notice.jaymoskingdoms.blanket") || k.contains("notice.jaymoskingdoms.gesture.blanket"),
			words("here, take", "take this", "have this", "put it on", "put this on", "i knitted", "a gift for", "it's yours", "on the house",
				"into your hands"), null));
		register(new Topic(REBUFF, k -> k.contains("greet.negative"), words("hmph", "ugh", "meh", "go away", "leave me alone", "bother someone else",
			"what now", "you again", "misfortune", "what do you want", "what is it", "stares you down", "*grunts"), null));
		register(new Topic(DANGER, k -> false, words("creeper", "viper", "snake", "zombie", "skeleton", "spider", "monster", "undead", "pillager", "illager", "raid",
			"witch", "phantom", "wolves", "bandit", "enderman", "endermen", "slime", "beast", "drowned", "careful", "watch out", "be safe",
			"stay safe", "dangerous", "lock your door", "lock the door", "eerie", "creepy crawl", "stick close to the village", "stray too far"),
			Replies::danger));
		register(new Topic(WEATHER, k -> false, words("rain", "storm", "thunder", "weather", "sunny", "sunshine", "the sun", "sunset", "sunrise",
			"snow", "chilly", "cold out", "breeze", "windy", "the wind", "the sky", "clouds", "fog", "starlit", "stars", "lovely day",
			"beautiful day", "nice day", "fine day", "fine morning", "beautiful morning", "lovely morning"), Replies::weather));
		register(new Topic(REST, k -> false, words("tired", "sleep", "bed", "yawn", "exhausted", "drained", "long day", "resting", "dream", "nap ",
			"weary", "collapse", "snore", "blankets", "night owl"), null));
		register(new Topic(FOOD, k -> false, words("hungry", "starving", "eat", "food", "bread", "cake", "dinner", "breakfast", "supper", "lunch",
			"stew", "cook", "culinary", "meal", "pie ", "soup", "meat", "ingredients"), Replies::food));
		register(new Topic(WORK, k -> false, words("work", "busy", "job", "chores", "harvest", "crops", "field", "farm", "forge", "furnace",
			"anvil", "sheep", "wool", "fishing", "fish ", "customer", "shift", "patrol", "on duty", "guard duty", "my post", "trade", "shop", "sell",
			"tools", "armor", "armour", "materials"), null));
		register(new Topic(GREET, k -> false, words("hello", "hey", "hi ", "hi,", "hi!", "hi.", "greetings", "good morning", "morning", "evening",
			"good to see", "howdy", "yo,", "yo!", "sup", "welcome", "pleasure to", "lay eyes", "back again"), null));
	}

	private Replies() {
	}

	/**
	 * Adds a topic, checked before those added after it (so a feature's own lines go ahead of the words above when it
	 * registers in its {@code register()}). Registered on both sides: the client picks it, the server answers it.
	 */
	public static synchronized void register(Topic topic) {
		TOPICS.removeIf(t -> t.name().equals(topic.name()));
		// a feature's topic goes ahead of the built-in word topics
		int at = 0;
		while (at < TOPICS.size() && !builtIn(TOPICS.get(at).name())) {
			at++;
		}
		TOPICS.add(builtIn(topic.name()) ? TOPICS.size() : at, topic);
	}

	private static boolean builtIn(String name) {
		return switch (name) {
			case GIFT, REBUFF, DANGER, WEATHER, WORK, REST, FOOD, GREET -> true;
			default -> false;
		};
	}

	/** A test for any of {@code words} starting a word in a line's lower-cased text ("creeper" finds "creepers", not "rain" in "drained"). */
	public static Predicate<String> words(String... words) {
		StringBuilder alt = new StringBuilder();
		for (String w : words) {
			if (!alt.isEmpty()) {
				alt.append('|');
			}
			alt.append("(?<![a-z])").append(Pattern.quote(w));
		}
		Pattern p = Pattern.compile(alt.toString());
		return text -> p.matcher(text).find();
	}

	/** Whether {@code answer} is a reply (an MCA {@code main} answer). */
	public static boolean is(@Nullable String answer) {
		return answer != null && answer.startsWith(ANSWER_PREFIX);
	}

	/** The MCA answer for replying to a line of {@code topic}. */
	public static String answer(String topic) {
		return ANSWER_PREFIX + topic;
	}

	/**
	 * The topic of a line a villager said: {@code key} its translation key (null if it had none), {@code text} the words as
	 * shown. Never null: a line that speaks of you is {@link #ABOUT_YOU}, anything else unknown {@link #GENERAL}, and their
	 * own answer to a reply {@link #NONE} (there is nothing in it to reply to again).
	 */
	public static String topicOf(@Nullable String key, String text) {
		String k = key == null ? "" : key;
		if (k.startsWith("talk_reply.") || k.contains(":talk_reply.")) {
			// (also put into a dialect: "rustic_talk.jaymoskingdoms:talk_reply...")
			return NONE;
		}
		String t = text.toLowerCase(Locale.ROOT).trim();
		List<Topic> topics;
		synchronized (Replies.class) {
			topics = List.copyOf(TOPICS);
		}
		for (Topic topic : topics) {
			if (topic.keys().test(k)) {
				return topic.name();
			}
		}
		Topic greet = null;
		for (Topic topic : topics) {
			if (GREET.equals(topic.name())) {
				// a hello is the last thing a line is taken for: "Hey! How's your day going?" wants an answer
				greet = topic;
			} else if (topic.words().test(t)) {
				return topic.name();
			}
		}
		if (t.endsWith("?") || t.endsWith("?\"")) {
			return QUESTION;
		}
		if (t.startsWith("*")) {
			return GESTURE;
		}
		if ((greet != null && greet.words().test(t)) || k.contains("dialogue.greet")) {
			return GREET;
		}
		// (Andy 2026-12-17) "A soul with no patron. The gods still see you." isn't news of theirs to hear out: it's about you
		if (OF_YOU.test(t + " ")) {
			return ABOUT_YOU;
		}
		return GENERAL;
	}

	/** Whether {@code topic} is one the server can answer. */
	static boolean known(String topic) {
		return switch (topic) {
			case QUESTION, GESTURE, ABOUT_YOU, GENERAL, AGAIN -> true;
			default -> simple(topic) != null || find(topic) != null;
		};
	}

	/**
	 * How the two simple replies are worded for a line of {@code topic} (Andy's pick p2): a gift or offer, a warning, a
	 * question, a greeting, the weather, a rebuff, their answer to you ({@link #ACK}), or anything else.
	 */
	public static String wording(String topic) {
		return switch (topic) {
			case GIFT, DANGER, QUESTION, GREET, WEATHER, REBUFF -> topic;
			case NONE -> ACK;
			default -> GENERAL;
		};
	}

	/** The simple reply for a line of {@code topic}: the positive one if {@code positive}, else the negative (red) one. */
	public static String simpleAnswer(String topic, boolean positive) {
		return answer((positive ? YES : NO) + "." + wording(topic));
	}

	/** Whether {@code answer} is the negative simple reply (shown in red). */
	public static boolean negative(@Nullable String answer) {
		return answer != null && answer.startsWith(ANSWER_PREFIX + NO + ".");
	}

	/** Whether {@code answer} is one of the two simple replies. */
	public static boolean simpleReply(@Nullable String answer) {
		return answer != null && (answer.startsWith(ANSWER_PREFIX + YES + ".") || negative(answer));
	}

	/** {@code topic} as a simple reply ({@code yes.<wording>} / {@code no.<wording>}): true for yes, false for no; null if it isn't one. */
	private static @Nullable Boolean simple(String topic) {
		int dot = topic.indexOf('.');
		if (dot < 0) {
			return null;
		}
		String head = topic.substring(0, dot);
		return YES.equals(head) ? Boolean.TRUE : NO.equals(head) ? Boolean.FALSE : null;
	}

	private static synchronized @Nullable Topic find(String name) {
		for (Topic t : TOPICS) {
			if (t.name().equals(name)) {
				return t;
			}
		}
		return null;
	}

	/**
	 * {@code player} picked the reply {@code answer} to what {@code who} said: their answer back, and hearts for hearing
	 * them out (once a day, not from one who is cold to you). Null when their answer is an offer, put to the player by
	 * {@link #offer} once the talk has closed.
	 */
	public static @Nullable Component reply(ServerPlayer player, LivingEntity who, String answer) {
		String topic = answer.substring(ANSWER_PREFIX.length());
		if (!known(topic)) {
			topic = GENERAL;
		}
		if (AGAIN.equals(topic)) {
			return again(player, who);
		}
		Boolean positive = simple(topic);
		if (positive != null) {
			return simple(player, who, positive, topic.substring(topic.indexOf('.') + 1));
		}
		boolean cold = cold(player, who);
		if (!cold) {
			long day = who.level().getGameTime() / DAY;
			String pair = who.getUUID() + "/" + player.getUUID();
			Long last = HEARD.get(pair);
			if (last == null || last != day) {
				HEARD.put(pair, day);
				McaCompat.hearts(who, player, LISTEN_HEARTS);
			}
		}
		Topic t = find(topic);
		if (t != null && t.answer() != null) {
			return t.answer().apply(player, who);
		}
		if (QUESTION.equals(topic)) {
			return question(player, who);
		}
		if (GENERAL.equals(topic)) {
			// (Andy's dialogue review) "Is that so?" gets one more thing out of them, on what they opened with
			Component more = GoOn.more(who, player);
			if (more != null) {
				return more;
			}
		}
		String key = "talk_reply.jaymoskingdoms." + topic + "." + tone(player, who);
		Integer ways = WAYS.get(topic);
		if (ways != null) {
			// (Andy 2026-12-17) a few ways of saying it, never the same twice running to the same person
			key += "." + way(player, who, topic, ways);
		}
		return Component.translatable(key, Recollections.nameTo(player, who));
	}

	/**
	 * (Andy's picks p2, p3) A simple reply: the positive one is a heart for hearing them out (once a day, as any reply) and a
	 * short warm answer; the negative one costs a heart (two off a proud or hot-headed one) and gets a hurt or flat one. Their
	 * answer is in their own voice, by what was answered ({@code wording}): a thank-you or a nod for the positive, hurt or a
	 * shrug for the negative.
	 */
	private static Component simple(ServerPlayer player, LivingEntity who, boolean positive, String wording) {
		boolean cold = cold(player, who);
		long day = who.level().getGameTime() / DAY;
		String pair = who.getUUID() + "/" + player.getUUID();
		if (positive) {
			Long last = HEARD.get(pair);
			if (!cold && (last == null || last != day)) {
				HEARD.put(pair, day);
				McaCompat.hearts(who, player, LISTEN_HEARTS);
			}
		} else {
			Temperaments.Temperament t = Temperaments.of(who);
			boolean proud = t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.HOTHEADED;
			McaCompat.hearts(who, player, -(proud ? NO_HEARTS_PROUD : NO_HEARTS));
		}
		String group = positive ? (switch (wording) {
			case GIFT, DANGER, GENERAL -> "thanks";
			default -> "nod";
		}) : (switch (wording) {
			case QUESTION, WEATHER, REBUFF -> "shrug";
			default -> "hurt";
		});
		String kind = (positive ? YES : NO) + "." + group;
		return Component.translatable("talk_reply.jaymoskingdoms." + kind + "." + tone(player, who) + "." + way(player, who, kind, SIMPLE_WAYS),
			Recollections.nameTo(player, who));
	}

	/**
	 * (Andy's picks r2, r3) Say that again: the last thing they said to you, word for word (a long speech whole, split again
	 * into its parts on your screen). Asked again within {@link #AGAIN_ROW}, a sharp or cold one sighs first ("I said...").
	 * Nothing to repeat: they say so.
	 */
	private static Component again(ServerPlayer player, LivingEntity who) {
		String tone = tone(player, who);
		LastWords.Heard heard = LastWords.last(who, player);
		if (heard == null) {
			return Component.translatable("talk_reply.jaymoskingdoms.again.nothing." + tone, Recollections.nameTo(player, who));
		}
		Component words = unwrapAgain(heard.words());
		long now = who.level().getGameTime();
		String pair = who.getUUID() + "/" + player.getUUID();
		Long last = AGAINS.put(pair, now);
		if (AGAINS.size() > 512) {
			AGAINS.clear();
		}
		if (last != null && now >= last && now - last <= AGAIN_ROW && ("sharp".equals(tone) || "cold".equals(tone))) {
			return Component.translatable(AGAIN_SIGH + way(player, who, AGAIN, SIMPLE_WAYS), words);
		}
		return words;
	}

	/** The lang key a sighed repeat starts with, then its way: the line said again is its one argument. */
	public static final String AGAIN_SIGH = "talk_again.jaymoskingdoms.sigh.";

	/** {@code words} less a sigh put round them by an earlier "say that again" (so it's never "I said: I said: ..."). */
	public static Component unwrapAgain(Component words) {
		if (words.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc && tc.getKey().startsWith(AGAIN_SIGH)
			&& tc.getArgs().length > 0 && tc.getArgs()[0] instanceof Component inner) {
			return inner;
		}
		return words;
	}

	/** "villager/player/topic" → the way last used, so the next is another. */
	private static final Map<String, Integer> LAST_WAY = new HashMap<>();

	/** Which of {@code ways} ways {@code who} answers {@code topic} to {@code player} with this time: any but the last one. */
	private static int way(ServerPlayer player, LivingEntity who, String topic, int ways) {
		String pair = who.getUUID() + "/" + player.getUUID() + "/" + topic;
		Integer last = LAST_WAY.get(pair);
		int n = who.getRandom().nextInt(last == null || ways < 2 ? ways : ways - 1);
		if (last != null && ways > 1 && n >= last) {
			n++;
		}
		if (LAST_WAY.size() > 512) {
			LAST_WAY.clear();
		}
		LAST_WAY.put(pair, n);
		return n;
	}

	/** How {@code who} words it to {@code player}: cold to one they're wary of or dislike, else by their personality. */
	static String tone(ServerPlayer player, LivingEntity who) {
		return Conversations.coldReply(player, who, cold(player, who)) ? "cold" : RefusalHints.tone(who);
	}

	private static boolean cold(ServerPlayer player, LivingEntity who) {
		if (who instanceof Villager v) {
			return Introductions.wary(player, v) || McaCompat.heartsOf(v, player) < RefusalHints.DISLIKE_HEARTS;
		}
		return false;
	}

	/**
	 * (Andy 2026-12-09, f2) Supper answered: a gentle soul with food on them offers you a bowl (Accept or Decline, {@link
	 * Offers#food}); one with nothing to share says so instead of offering what they haven't got.
	 */
	private static @Nullable Component food(ServerPlayer player, LivingEntity who) {
		String tone = tone(player, who);
		Component name = Recollections.nameTo(player, who);
		if (!"gentle".equals(tone)) {
			return Component.translatable("talk_reply.jaymoskingdoms.food." + tone, name);
		}
		if (!Offers.hasFood(who)) {
			return Component.translatable("talk_reply.jaymoskingdoms.food.gentle_none", name);
		}
		OFFERS.put(player.getUUID(), p -> Offers.food(p, who, Component.translatable("talk_reply.jaymoskingdoms.food.gentle", name)));
		return null;
	}

	/** The offer {@link #reply} held back for {@code player}, put to them now; nothing if there was none. */
	public static void offer(ServerPlayer player, LivingEntity who) {
		java.util.function.Consumer<ServerPlayer> put = OFFERS.remove(player.getUUID());
		if (put != null) {
			put.accept(player);
		}
	}

	/** A warning answered "Seen any? Where?": the nearest monster about and which way, or none just now. */
	private static Component danger(ServerPlayer player, LivingEntity who) {
		String tone = tone(player, who);
		Component name = Recollections.nameTo(player, who);
		LivingEntity nearest = null;
		double best = DANGER_RANGE * DANGER_RANGE;
		// (Andy: the desert's folk count its vipers)
		boolean desert = Vipers.country(who);
		for (LivingEntity e : who.level().getEntitiesOfClass(LivingEntity.class, who.getBoundingBox().inflate(DANGER_RANGE),
			e -> (e instanceof Enemy || desert && Vipers.is(e)) && e.isAlive())) {
			double d = e.distanceToSqr(who);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		if (nearest == null) {
			return Component.translatable("talk_reply.jaymoskingdoms.danger.none." + tone, name);
		}
		return Component.translatable("talk_reply.jaymoskingdoms.danger.seen." + tone, name, Vipers.is(nearest) ? Vipers.name() : nearest.getType().getDescription(),
			Sightings.direction(who.blockPosition(), nearest.blockPosition()));
	}

	/** A word on the weather answered: what the sky is doing now. */
	private static Component weather(ServerPlayer player, LivingEntity who) {
		String sky = !(who.level() instanceof ServerLevel level) ? "clear"
			: level.isThundering() ? "storm" : level.isRaining() ? "rain" : "clear";
		return Component.translatable("talk_reply.jaymoskingdoms.weather." + sky + "." + tone(player, who), Recollections.nameTo(player, who));
	}

	/** Their question answered ("Well enough. And you?"): how they are, by their mood. */
	private static Component question(ServerPlayer player, LivingEntity who) {
		int mood = who instanceof Villager v ? McaCompat.mood(v) : 0;
		String how = mood >= 5 ? "good" : mood <= -5 ? "bad" : "fair";
		return Component.translatable("talk_reply.jaymoskingdoms.question." + how + "." + tone(player, who), Recollections.nameTo(player, who));
	}
}
